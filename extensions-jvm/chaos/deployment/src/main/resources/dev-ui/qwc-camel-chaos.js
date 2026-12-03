/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
import {css, html, nothing} from 'lit';
import {JsonRpc} from 'jsonrpc';
import {notifier} from 'notifier';
import {QwcCamelCore} from '../camel-quarkus-core/qwc-camel-core.js';
import {columnBodyRenderer} from '@vaadin/grid/lit.js';
import '@vaadin/button';
import '@vaadin/grid';
import '@vaadin/text-field';
import '@qomponent/qui-badge';

export class QwcCamelChaos extends QwcCamelCore {
    static styles = [QwcCamelCore.styles, css`
        :host {
            gap: var(--lumo-space-s);
            padding: var(--lumo-space-m);
            box-sizing: border-box;
            overflow: auto;
        }

        .toolbar {
            display: flex;
            gap: var(--lumo-space-s);
            align-items: baseline;
        }

        .toolbar vaadin-text-field {
            flex: 1;
        }

        .error {
            color: var(--lumo-error-text-color);
        }

        .warning {
            color: var(--lumo-warning-text-color);
        }
    `];

    static properties = {
        _rule: {state: true},
        _error: {state: true},
        _warnings: {state: true},
        _busy: {state: true},
        _seed: {state: true},
    };

    constructor() {
        super('chaos', {});
        this._rule = '';
        this._error = '';
        this._warnings = [];
        this._busy = false;
        this._seed = '';
        // The inherited jsonRpc reads the dev console from camel-quarkus-core
        this._chaosRpc = new JsonRpc(this);
        this._chaosRpc._setExtensionName('camel-quarkus-chaos');
    }

    hotReload() {
        // A request cut off by a reload never gets its reply
        this._busy = false;
        super.hotReload();
    }

    updated(changedProperties) {
        super.updated?.(changedProperties);
        // The seed is a 64-bit number, which JSON.parse rounds. The rounded value only tells when to fetch the exact one
        const rounded = this._consoleData?.report?.seed;
        if (rounded !== undefined && rounded !== this._roundedSeed) {
            this._roundedSeed = rounded;
            this._chaosRpc.getSeed().then(response => {
                const result = JSON.parse(response.result);
                if (result.error) {
                    throw new Error(result.error);
                }
                this._seed = result.seed;
            }).catch(() => {
                this._seed = '';
                // Try again at the next update, unless a newer seed is already being fetched
                if (this._roundedSeed === rounded) {
                    this._roundedSeed = undefined;
                }
            });
        }
    }

    render() {
        const data = this._consoleData;
        if (!data) {
            return html`<p>Loading...</p>`;
        }
        if (data.enabled === false) {
            return html`<p>${data.reason ?? 'Chaos is off'}</p>`;
        }
        if (data.enabled !== true) {
            return html`<p>The chaos dev console is not available, so this page cannot tell whether chaos is on.</p>`;
        }
        const rules = data.rules ?? [];
        const report = data.report ?? {};
        // The report also has the rules that were removed or replaced, which still count towards the verdict
        const current = new Set(rules.map(rule => this._ruleKey(rule)));
        const pastRules = (report.rules ?? []).filter(rule => !current.has(this._ruleKey(rule)));
        return html`
            <div class="toolbar">
                <vaadin-text-field
                        label="Chaos rule"
                        placeholder="endpoint=direct:orders error rate=0.5 until=1m"
                        .value="${this._rule}"
                        @value-changed="${e => this._rule = e.detail.value}"
                        @keydown="${e => e.key === 'Enter' && this._add()}">
                </vaadin-text-field>
                <vaadin-button theme="primary" ?disabled="${this._busy || !this._rule.trim()}" @click="${this._add}">Add</vaadin-button>
                <vaadin-button theme="error" ?disabled="${this._busy || rules.length === 0}" @click="${this._clear}">Clear all</vaadin-button>
            </div>
            ${this._error ? html`<div class="error">${this._error}</div>` : nothing}
            ${this._warnings.map(warning => html`<div class="warning">${warning}</div>`)}
            <h4>Rules</h4>
            <vaadin-grid .items="${rules}" theme="no-border row-stripes wrap-cell-content" all-rows-visible>
                <vaadin-grid-column path="id" header="ID" width="6em" flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column header="Rule" ${columnBodyRenderer(rule => html`
                    <div>${rule.description}</div>
                    ${this.codeStyleRenderer(rule.rule)}`, [])}></vaadin-grid-column>
                <vaadin-grid-column path="state" header="State" auto-width flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column path="matches" header="Matches" auto-width flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column header="Faults" auto-width flex-grow="0"
                    ${columnBodyRenderer(rule => this._faults(rule), [])}></vaadin-grid-column>
                <vaadin-grid-column path="expectation.outcome" header="Expectation" auto-width flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column header="" auto-width flex-grow="0" ${columnBodyRenderer(rule => html`
                    <vaadin-button theme="small error" ?disabled="${this._busy}" @click="${() => this._remove(rule.id)}">Remove</vaadin-button>`, [this._busy])}>
                </vaadin-grid-column>
                <span slot="empty-state">No rules</span>
            </vaadin-grid>
            <div class="toolbar">
                <h4>Report</h4>
                <vaadin-button theme="small error" ?disabled="${this._busy}" @click="${this._reset}">Clear rules and reset report</vaadin-button>
            </div>
            <div>
                Verdict: <qui-badge small><span>${report.verdict}</span></qui-badge>
                | Messages lost: ${report.lost} | Seed: ${this.codeStyleRenderer(this._seed)}
            </div>
            ${(report.reasons ?? []).map(reason => html`<div class="error">${reason}</div>`)}
            <vaadin-grid .items="${report.routes ?? []}" theme="no-border row-stripes" all-rows-visible>
                <vaadin-grid-column path="route" header="Route"></vaadin-grid-column>
                <vaadin-grid-column path="completed" header="Completed"></vaadin-grid-column>
                <vaadin-grid-column path="failed" header="Failed"></vaadin-grid-column>
                <vaadin-grid-column path="handled" header="Handled"></vaadin-grid-column>
                <vaadin-grid-column path="redeliveries" header="Redeliveries"></vaadin-grid-column>
                <span slot="empty-state">No data available</span>
            </vaadin-grid>
            ${pastRules.length > 0 ? this._renderPastRules(pastRules) : nothing}
        `;
    }

    _renderPastRules(pastRules) {
        return html`
            <h4>Past rules</h4>
            <vaadin-grid .items="${pastRules}" theme="no-border row-stripes wrap-cell-content" all-rows-visible>
                <vaadin-grid-column header="ID" width="6em" flex-grow="0"
                    ${columnBodyRenderer(rule => rule.version > 1 ? `${rule.id} v${rule.version}` : rule.id, [])}></vaadin-grid-column>
                <vaadin-grid-column header="Rule" ${columnBodyRenderer(rule => html`
                    <div>${rule.description}</div>
                    ${this.codeStyleRenderer(rule.rule)}`, [])}></vaadin-grid-column>
                <vaadin-grid-column path="state" header="State" auto-width flex-grow="0"></vaadin-grid-column>
                <vaadin-grid-column header="Faults" auto-width flex-grow="0"
                    ${columnBodyRenderer(rule => this._faults(rule), [])}></vaadin-grid-column>
                <vaadin-grid-column path="expectation.outcome" header="Expectation" auto-width flex-grow="0"></vaadin-grid-column>
            </vaadin-grid>
        `;
    }

    _ruleKey(rule) {
        return `${rule.id}:${rule.version}`;
    }

    _faults(rule) {
        return Object.values(rule.fired ?? {}).reduce((total, count) => total + count, 0);
    }

    _add() {
        if (!this._rule.trim()) {
            return;
        }
        const rules = this._rule;
        this._call(() => this._chaosRpc.addRules({'rules': rules}), result => {
            // Keep a rule that was typed while waiting for the reply
            if (this._rule === rules) {
                this._rule = '';
            }
            this._warnings = result.warnings;
            notifier.showInfoMessage(`Added ${result.ids.join(', ')}`);
        });
    }

    _remove(id) {
        this._call(() => this._chaosRpc.removeRule({'id': id}), result => {
            notifier.showInfoMessage(result.removed ? `Removed ${id}` : `${id} was already removed`);
        });
    }

    _clear() {
        this._call(() => this._chaosRpc.clearRules());
    }

    _reset() {
        this._call(() => this._chaosRpc.reset());
    }

    _call(request, onSuccess) {
        if (this._busy) {
            return;
        }
        this._busy = true;
        this._error = '';
        this._warnings = [];
        request().then(response => {
            const result = JSON.parse(response.result);
            if (result.error) {
                this._error = result.error;
                return;
            }
            onSuccess?.(result);
            // Show the change now instead of at the next update
            this.hotReload();
        }).catch(error => {
            this._error = error?.error?.message ?? 'The request failed';
        }).finally(() => {
            this._busy = false;
        });
    }
}

customElements.define('qwc-camel-chaos', QwcCamelChaos);
