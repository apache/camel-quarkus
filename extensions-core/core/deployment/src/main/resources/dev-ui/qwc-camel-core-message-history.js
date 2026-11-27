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
import '@vaadin/vertical-layout';
import '@qomponent/qui-badge';
import './qwc-camel-core-trace-steps.js';

export class QwcCamelCoreMessageHistory extends QwcCamelCore {

    static styles = [QwcCamelCore.styles, css`
        .summary {
            align-items: baseline;
        }

        qwc-camel-core-trace-steps {
            padding: 0 10px 10px 10px;
        }
    `];

    constructor() {
        super('message-history');
        this._events = [];
    }

    willUpdate(changed) {
        super.willUpdate?.(changed);
        if (changed.has('_consoleData')) {
            const events = [...(this.consoleData()['traces'] ?? [])].sort((a, b) => a.uid - b.uid);
            // Only hand the step viewer new steps when they changed, so it keeps its scroll position and focus
            const same = events.length === this._events.length && events.every((event, i) =>
                event.uid === this._events[i].uid && event.done === this._events[i].done && event.failed === this._events[i].failed);
            if (!same) {
                this._events = events;
            }
        }
    }

    render() {
        const data = this.consoleData();
        if (data['name'] === undefined) {
            if (this._consoleData === undefined) {
                return super.redenderNoDataAvailableMessage();
            }
            return html`
                <vaadin-horizontal-layout class="empty-container">
                    Message history is not available because Camel tracing is not set up. Set camel.trace.standby=true to capture it.
                </vaadin-horizontal-layout>`;
        }
        const events = this._events;
        if (events.length === 0) {
            // The console cannot tell these two cases apart
            return html`
                <vaadin-horizontal-layout class="empty-container">
                    No completed exchange yet. Message history also needs camel.main.messageHistory=true, which dev mode sets by default.
                </vaadin-horizontal-layout>`;
        }
        const first = events[0];
        const last = events.findLast(event => event.last && event.routeId === first.routeId);
        return html`
            <vaadin-horizontal-layout theme="spacing padding" class="summary">
                <span>Latest completed exchange</span>
                ${super.codeStyleRenderer(first.exchangeId)}
                <span>from route</span>
                ${super.codeStyleRenderer(first.routeId)}
                ${last?.elapsed !== undefined ? html`<span>in</span>${super.codeStyleRenderer(last.elapsed + ' ms')}` : ''}
                ${events.some(event => event.failed)
                    ? html`<qui-badge small level="error"><span>Failed</span></qui-badge>`
                    : html`<qui-badge small level="success"><span>Completed</span></qui-badge>`}
            </vaadin-horizontal-layout>
            <qwc-camel-core-trace-steps .events="${events}"></qwc-camel-core-trace-steps>
        `;
    }
}

customElements.define('qwc-camel-core-message-history', QwcCamelCoreMessageHistory);
