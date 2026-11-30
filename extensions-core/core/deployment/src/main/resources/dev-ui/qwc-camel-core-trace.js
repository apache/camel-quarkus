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
import {css, html} from 'qwc-hot-reload-element';
import {QwcCamelCore} from "./qwc-camel-core.js";
import {columnBodyRenderer} from '@vaadin/grid/lit.js';
import '@vaadin/grid';
import '@vaadin/grid/vaadin-grid-sort-column.js';
import '@vaadin/button';
import '@vaadin/checkbox';
import '@vaadin/split-layout';
import '@vaadin/vertical-layout';
import '@qomponent/qui-badge';
import './qwc-camel-core-trace-steps.js';

export class QwcCamelCoreTrace extends QwcCamelCore {

    static styles = [QwcCamelCore.styles, css`
        .content {
            flex: 1;
            min-height: 0;
            display: flex;
            flex-direction: column;
        }

        .content > vaadin-grid, .pane > vaadin-grid {
            flex: 1;
            min-height: 0;
        }

        .pane {
            display: flex;
            flex-direction: column;
            min-height: 0;
            overflow: hidden;
        }

        .status {
            align-items: baseline;
        }

        .note {
            color: var(--lumo-secondary-text-color);
            font-size: 85%;
        }

        .note.evicted {
            padding: 0 10px;
            font-style: italic;
        }

        qwc-camel-core-trace-steps {
            padding: 10px;
            min-height: 0;
        }
    `];

    static properties = {
        filterText: {state: true},
        _status: {state: true},
        _selectedExchangeId: {state: true},
        _pausedTraces: {state: true},
    };

    constructor() {
        super('trace', {'dump': 'true'});
        this.filterText = '';
        this._status = undefined;
        this._selectedExchangeId = undefined;
        // Set while the list is paused: the traces it shows
        this._pausedTraces = undefined;
        // The selected exchange as last seen. The trace buffer is small, so on a busy route an exchange may be
        // evicted, in whole or in part, while it is being inspected
        this._selectedSnapshot = undefined;
        // Exchange summaries by exchange id, reused while their steps are unchanged. The grids reset their scroll
        // position and focus when given new objects, so only hand them new ones when something actually changed
        this._summaries = new Map();
        // All exchanges in the buffer, and the ones the filter lets through
        this._allExchanges = [];
        this._exchangeList = [];
        this._selectedExchange = undefined;
    }

    willUpdate(changed) {
        super.willUpdate?.(changed);
        const tracesChanged = changed.has('_consoleData') || changed.has('_pausedTraces');
        if (tracesChanged) {
            this._allExchanges = this._exchanges();
        }
        if (tracesChanged || changed.has('filterText')) {
            const text = this.filterText.toLowerCase();
            this._exchangeList = this._allExchanges.filter(exchange => !text
                || (exchange.routeId ?? '').toLowerCase().includes(text)
                || exchange.exchangeId.toLowerCase().includes(text));
        }
        // Look the selection up in every exchange, so filtering it out of the list does not look like an eviction
        if (tracesChanged || changed.has('_selectedExchangeId')) {
            this._selectedExchange = this._selected(this._allExchanges);
        }
    }

    hotReload() {
        super.hotReload();
        // Tracing is turned off again when the application restarts, so refresh the status too
        this._updateStatus({});
    }

    _updateStatus(options) {
        this.jsonRpc.getConsoleJSON({'id': 'trace', 'options': options}).then(response => {
            this._status = JSON.parse(response.result);
        });
    }

    _enabled() {
        // The streamed dump carries the current state, so it also reflects changes made elsewhere
        return this.consoleData()['enabled'] ?? this._status?.enabled;
    }

    _traces() {
        return this._pausedTraces ?? this.consoleData()['traces'] ?? [];
    }

    _togglePause() {
        this._pausedTraces = this._pausedTraces ? undefined : [...(this.consoleData()['traces'] ?? [])];
    }

    _exchanges() {
        const byExchange = new Map();
        this._traces().forEach(event => {
            if (!byExchange.has(event.exchangeId)) {
                byExchange.set(event.exchangeId, []);
            }
            byExchange.get(event.exchangeId).push(event);
        });
        const summaries = [...byExchange.entries()].map(([exchangeId, events]) => this._reuse(this._summarise(exchangeId, events)));
        // Forget exchanges that have left the buffer
        this._summaries = new Map(summaries.map(summary => [summary.exchangeId, summary]));
        return summaries.sort((a, b) => b.timestamp - a.timestamp);
    }

    // Camel records a step when its processor starts, and sets done, elapsed and any exception when it finishes, so a
    // step seen in flight must be refreshed once it completes
    static _sameStep(a, b) {
        return a !== undefined && a.uid === b.uid && a.done === b.done && a.failed === b.failed;
    }

    _reuse(summary) {
        const previous = this._summaries.get(summary.exchangeId);
        const unchanged = previous
            && previous.steps === summary.steps
            && summary.events.every((event, i) => QwcCamelCoreTrace._sameStep(previous.events[i], event));
        if (unchanged) {
            return previous;
        }
        this._summaries.set(summary.exchangeId, summary);
        return summary;
    }

    _summarise(exchangeId, events) {
        events.sort((a, b) => a.uid - b.uid);
        const first = events[0];
        // The buffer evicts the oldest events first, so an exchange may have lost its start. Its first remaining
        // event may then belong to a sub-route, so the route, completion and elapsed time of the exchange are unknown
        const partial = !first.first;
        const last = partial ? undefined : events.findLast(event => event.last && event.routeId === first.routeId);
        return {
            exchangeId: exchangeId,
            routeId: partial ? undefined : first.routeId,
            timestamp: first.timestamp,
            steps: events.length,
            elapsed: last?.elapsed,
            failed: events.some(event => event.failed),
            done: last !== undefined,
            partial: partial,
            events: events,
        };
    }

    _selected(exchanges) {
        if (this._selectedExchangeId === undefined) {
            return undefined;
        }
        const current = exchanges.find(exchange => exchange.exchangeId === this._selectedExchangeId);
        const previous = this._selectedSnapshot?.exchangeId === this._selectedExchangeId ? this._selectedSnapshot : undefined;
        if (!current) {
            if (previous && !previous.evicted) {
                // Same steps as before, so the step viewer keeps its position
                this._selectedSnapshot = {...previous, evicted: true};
            }
            return previous ? this._selectedSnapshot : undefined;
        }
        if (previous && !previous.evicted
            && current.events.every(event => QwcCamelCoreTrace._sameStep(previous.byUid.get(event.uid), event))) {
            return previous;
        }
        // Keep steps seen earlier that have since been evicted, and add or refresh the current ones
        const events = new Map((previous?.events ?? []).map(event => [event.uid, event]));
        current.events.forEach(event => events.set(event.uid, event));
        const snapshot = this._summarise(current.exchangeId, [...events.values()]);
        snapshot.byUid = events;
        this._selectedSnapshot = snapshot;
        return snapshot;
    }

    render() {
        if (this._status !== undefined && this._status['enabled'] === undefined) {
            return html`
                <vaadin-horizontal-layout class="empty-container">
                    Camel tracing is not available. Set camel.trace.standby=true to allow tracing to be turned on at runtime.
                </vaadin-horizontal-layout>`;
        }
        const exchanges = this._exchangeList;
        const selected = this._selectedExchange;
        return html`
            <vaadin-horizontal-layout theme="spacing padding" class="status">
                <vaadin-checkbox
                        label="Tracing enabled"
                        .checked="${this._enabled() === true}"
                        @change="${e => this._updateStatus({'enabled': String(e.target.checked)})}">
                </vaadin-checkbox>
                <vaadin-button theme="small" @click="${() => this._togglePause()}">
                    <vaadin-icon slot="prefix" icon="font-awesome-solid:${this._pausedTraces ? 'play' : 'pause'}"></vaadin-icon>
                    ${this._pausedTraces ? 'Resume' : 'Pause'}
                </vaadin-button>
                ${this._status?.bodyMaxChars !== undefined ? html`
                    <span class="note">Message bodies longer than ${this._status.bodyMaxChars} characters are clipped (camel.trace.bodyMaxChars)</span>` : ''}
            </vaadin-horizontal-layout>
            <vaadin-horizontal-layout theme="spacing padding">
                <vaadin-text-field
                        style="width: 100%"
                        placeholder="Filter by route or exchange ID"
                        @input=${e => this.filterText = e.target.value}
                        clear-button-visible>
                    <vaadin-icon slot="prefix" icon="font-awesome-solid:magnifying-glass"></vaadin-icon>
                </vaadin-text-field>
            </vaadin-horizontal-layout>
            ${this._renderContent(exchanges, selected)}
        `;
    }

    _renderContent(exchanges, selected) {
        const list = exchanges.length === 0 ? this._renderEmpty() : this._renderExchanges(exchanges, selected);
        if (!selected) {
            return html`<div class="content">${list}</div>`;
        }
        // Split the height between the exchange list and the steps of the selected exchange
        return html`
            <vaadin-split-layout orientation="vertical" class="content">
                <div class="pane" style="flex: 0 0 35%">${list}</div>
                <div class="pane">${this._renderSelected(selected)}</div>
            </vaadin-split-layout>`;
    }

    _renderSelected(selected) {
        const notes = [];
        if (selected.evicted) {
            notes.push('This exchange is no longer in the trace buffer, showing the steps captured earlier.');
        }
        if (selected.partial) {
            notes.push('Earlier steps of this exchange were evicted from the trace buffer before they could be shown.');
        }
        return html`
            ${notes.map(note => html`<span class="note evicted">${note}</span>`)}
            <qwc-camel-core-trace-steps .events="${selected.events}"></qwc-camel-core-trace-steps>`;
    }

    _renderEmpty() {
        const message = this._enabled()
            ? 'Waiting for exchanges to be traced'
            : 'Tracing is disabled. Enable it to capture exchanges.';
        return html`
            <vaadin-horizontal-layout class="empty-container">
                ${message}
            </vaadin-horizontal-layout>`;
    }

    _renderExchanges(exchanges, selected) {
        return html`
            <vaadin-grid .items="${exchanges}"
                         .selectedItems="${selected ? [selected] : []}"
                         item-id-path="exchangeId"
                         theme="no-border row-stripes"
                         @active-item-changed="${e => this._select(e.detail.value)}">
                <vaadin-grid-sort-column
                        path="timestamp"
                        auto-width
                        header="Started"
                        ${columnBodyRenderer((exchange) => super.codeStyleRenderer(super.toDate(exchange.timestamp)), [])}
                        resizable>
                </vaadin-grid-sort-column>
                <vaadin-grid-sort-column
                        path="routeId"
                        auto-width
                        header="Route ID"
                        ${columnBodyRenderer((exchange) => super.codeStyleRenderer(exchange.routeId), [])}
                        resizable>
                </vaadin-grid-sort-column>
                <vaadin-grid-sort-column
                        path="exchangeId"
                        header="Exchange ID"
                        ${columnBodyRenderer((exchange) => super.codeStyleRenderer(exchange.exchangeId), [])}
                        resizable>
                </vaadin-grid-sort-column>
                <vaadin-grid-sort-column
                        path="steps"
                        auto-width
                        header="Steps"
                        ${columnBodyRenderer((exchange) => super.numericPillStyleRenderer(exchange.steps), [])}
                        resizable>
                </vaadin-grid-sort-column>
                <vaadin-grid-sort-column
                        path="elapsed"
                        auto-width
                        header="Elapsed"
                        ${columnBodyRenderer((exchange) => super.codeStyleRenderer(exchange.elapsed !== undefined ? exchange.elapsed + ' ms' : ''), [])}
                        resizable>
                </vaadin-grid-sort-column>
                <vaadin-grid-column
                        auto-width
                        header="Status"
                        ${columnBodyRenderer((exchange) => this._statusRenderer(exchange), [])}
                        resizable>
                </vaadin-grid-column>
            </vaadin-grid>
        `;
    }

    _statusRenderer(exchange) {
        const partial = exchange.partial ? html` <qui-badge small level="warning"><span>Partial</span></qui-badge>` : '';
        if (exchange.failed) {
            return html`<qui-badge small level="error"><span>Failed</span></qui-badge>${partial}`;
        }
        if (exchange.partial) {
            // Whether it completed is unknown without the start of the exchange
            return partial;
        }
        if (exchange.done) {
            return html`<qui-badge small level="success"><span>Completed</span></qui-badge>`;
        }
        return html`<qui-badge small><span>In progress</span></qui-badge>`;
    }

    _select(exchange) {
        // The grid deselects when the active row is clicked again, so keep the current exchange in that case
        if (exchange) {
            this._selectedExchangeId = exchange.exchangeId;
        }
    }
}

customElements.define('qwc-camel-core-trace', QwcCamelCoreTrace);
