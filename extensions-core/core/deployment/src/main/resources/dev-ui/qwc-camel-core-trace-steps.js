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
import {LitElement, css, html} from 'lit';
import {columnBodyRenderer} from '@vaadin/grid/lit.js';
import '@vaadin/grid';
import '@vaadin/button';
import '@vaadin/horizontal-layout';
import '@qomponent/qui-badge';

/**
 * Steps through the events Camel's backlog tracer captured for an exchange: one event per processor, each holding
 * a snapshot of the message at that point.
 */
export class QwcCamelCoreTraceSteps extends LitElement {

    static styles = css`
        :host {
            display: flex;
            gap: 10px;
            min-height: 0;
            flex: 1;
        }

        .steps {
            flex: 0 0 40%;
            min-width: 0;
        }

        .steps vaadin-grid {
            height: 100%;
        }

        .details {
            flex: 1;
            min-width: 0;
            overflow: auto;
            display: flex;
            flex-direction: column;
            gap: 10px;
            padding: 0 10px 15px 0;
        }

        h4 {
            margin: 0;
        }

        pre {
            margin: 0;
            font-size: 85%;
            white-space: pre-wrap;
            word-break: break-all;
        }

        pre.body {
            max-height: 300px;
            overflow: auto;
        }

        table {
            border-collapse: collapse;
            font-size: 85%;
        }

        td {
            padding: 2px 15px 2px 0;
            vertical-align: top;
        }

        code {
            font-size: 85%;
        }

        .note {
            color: var(--lumo-secondary-text-color);
            font-size: 85%;
            font-style: italic;
        }

        .match {
            font-weight: bold;
            background: var(--lumo-primary-color-10pct);
        }
    `;

    static properties = {
        events: {type: Array},
        _selectedUid: {state: true},
    };

    constructor() {
        super();
        this.events = [];
        this._selectedUid = undefined;
    }

    willUpdate(changed) {
        // Keep the selected step across stream updates, unless it is gone, e.g. a different exchange was selected
        if (changed.has('events') && !this.events.some(event => event.uid === this._selectedUid)) {
            this._selectedUid = this.events[0]?.uid;
        }
    }

    render() {
        const index = this._selectedIndex();
        return html`
            <div class="steps">
                <vaadin-grid .items="${this.events}"
                             .selectedItems="${index >= 0 ? [this.events[index]] : []}"
                             theme="compact no-border row-stripes"
                             @active-item-changed="${e => this._select(e.detail.value)}">
                    <vaadin-grid-column
                            header="#"
                            auto-width
                            flex-grow="0"
                            ${columnBodyRenderer((event) => html`${this.events.indexOf(event) + 1}`, [this.events])}>
                    </vaadin-grid-column>
                    <vaadin-grid-column
                            header="Route"
                            auto-width
                            ${columnBodyRenderer((event) => html`<code>${event.routeId ?? ''}</code>`, [])}
                            resizable>
                    </vaadin-grid-column>
                    <vaadin-grid-column
                            header="Processor"
                            ${columnBodyRenderer((event) => this._processorRenderer(event), [])}
                            resizable>
                    </vaadin-grid-column>
                    <vaadin-grid-column
                            header="Elapsed"
                            auto-width
                            flex-grow="0"
                            ${columnBodyRenderer((event) => html`<code>${event.elapsed} ms</code>`, [])}>
                    </vaadin-grid-column>
                    <span slot="empty-state">No steps</span>
                </vaadin-grid>
            </div>
            <div class="details">
                ${index >= 0 ? this._renderStep(this.events[index], index) : ''}
            </div>
        `;
    }

    _processorRenderer(event) {
        const indent = Math.max(0, (event.nodeLevel ?? 1) - 1);
        return html`
            <code style="padding-left: ${indent}em">${this._label(event)}</code>
            ${event.failed ? html`<qui-badge small level="error"><span>Failed</span></qui-badge>` : ''}`;
    }

    _label(event) {
        if (event.first) {
            return `from ${event.endpointUri ?? ''}`;
        }
        if (event.last && !event.nodeLabel) {
            return 'end';
        }
        return event.nodeLabel ?? event.nodeShortName ?? event.nodeId ?? '';
    }

    _renderStep(event, index) {
        const message = event.message ?? {};
        return html`
            <vaadin-horizontal-layout theme="spacing" style="align-items: baseline">
                <vaadin-button theme="small" ?disabled="${index === 0}"
                               @click="${() => this._select(this.events[index - 1])}">Previous</vaadin-button>
                <vaadin-button theme="small" ?disabled="${index === this.events.length - 1}"
                               @click="${() => this._select(this.events[index + 1])}">Next</vaadin-button>
                <span>Step ${index + 1} of ${this.events.length}</span>
            </vaadin-horizontal-layout>
            <table>
                ${this._detailRow('Route', event.routeId)}
                ${this._detailRow('Node ID', event.nodeId)}
                ${this._detailRow('Processor', this._label(event))}
                ${this._detailRow('Endpoint', event.endpointUri)}
                ${this._detailRow('Source', event.location)}
                ${this._detailRow('Exchange ID', event.exchangeId)}
                ${this._detailRow('Timestamp', this._toDate(event.timestamp))}
                ${this._detailRow('Elapsed', event.elapsed !== undefined ? event.elapsed + ' ms' : undefined)}
                ${this._detailRow('Thread', event.threadName)}
            </table>
            ${this._renderCode(event.code)}
            ${this._renderException(event.exception)}
            ${this._renderBody(message.body)}
            ${this._renderKeyValues('Headers', message.headers)}
            ${this._renderKeyValues('Exchange variables', message.exchangeVariables)}
            ${this._renderKeyValues('Exchange properties', message.exchangeProperties)}
        `;
    }

    _renderBody(body) {
        if (!body) {
            return '';
        }
        // Camel clips a body longer than camel.trace.bodyMaxChars and says so at the end of the value
        const value = body.value === undefined || body.value === null ? undefined : this._unescape(body.value);
        return html`
            <h4>Body <code>${body.type ?? ''}</code>${body.size !== undefined ? html` <code>(${body.size} bytes)</code>` : ''}</h4>
            ${value !== undefined ? html`<pre class="body">${value}</pre>` : html`<span class="note">No body</span>`}`;
    }

    _renderException(exception) {
        if (!exception) {
            return '';
        }
        return html`
            <h4>Exception <code>${exception.type ?? ''}</code></h4>
            ${exception.message ? html`<pre>${exception.message}</pre>` : ''}
            ${exception.stackTrace ? html`<pre class="body">${this._unescape(exception.stackTrace)}</pre>` : ''}`;
    }

    _renderCode(code) {
        if (!code || code.length === 0) {
            return '';
        }
        return html`
            <h4>Source</h4>
            <pre>${code.map(line => html`<span class="${line.match ? 'match' : ''}">${String(line.line).padStart(4)}  ${this._unescape(line.code)}</span>\n`)}</pre>`;
    }

    _renderKeyValues(title, entries) {
        if (!entries || entries.length === 0) {
            return '';
        }
        return html`
            <h4>${title}</h4>
            <table>
                ${entries.map(entry => html`
                    <tr>
                        <td><code>${entry.key}</code></td>
                        <td><code>${entry.type ?? ''}</code></td>
                        <td><code>${typeof entry.value === 'string' ? entry.value : JSON.stringify(entry.value)}</code></td>
                    </tr>`)}
            </table>`;
    }

    _detailRow(label, value) {
        if (value === undefined || value === null || value === '') {
            return '';
        }
        return html`<tr><td>${label}</td><td><code>${value}</code></td></tr>`;
    }

    _select(event) {
        // The grid deselects when the active row is clicked again, so keep the current step in that case
        if (event) {
            this._selectedUid = event.uid;
        }
    }

    _selectedIndex() {
        return this.events.findIndex(event => event.uid === this._selectedUid);
    }

    _toDate(value) {
        return value ? new Date(value).toLocaleString().replace(',', '') : '';
    }

    // Camel escapes the body value, source code lines and stack traces for JSON before the console JSON is serialized.
    // Other values, such as headers and the exception message, are not escaped, so must be shown as they are
    _unescape(value) {
        if (typeof value !== 'string') {
            return value ?? '';
        }
        return value.replace(/\\(u[0-9a-fA-F]{4}|.)/g, (match, escaped) => {
            if (escaped.length === 5) {
                return String.fromCharCode(parseInt(escaped.substring(1), 16));
            }
            return this._escapes[escaped] ?? escaped;
        });
    }

    _escapes = {'n': '\n', 'r': '\r', 't': '\t', 'b': '\b', 'f': '\f'};
}

customElements.define('qwc-camel-core-trace-steps', QwcCamelCoreTraceSteps);
