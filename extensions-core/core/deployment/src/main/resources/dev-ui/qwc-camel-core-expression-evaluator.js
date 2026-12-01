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
import {css, html, QwcHotReloadElement} from 'qwc-hot-reload-element';
import {JsonRpc} from 'jsonrpc';
import '@vaadin/button';
import '@vaadin/details';
import '@vaadin/icon';
import '@vaadin/select';
import '@vaadin/text-area';
import '@vaadin/text-field';
import '@qomponent/qui-badge';

const MODES = [
    {label: 'Expression', value: 'expression'},
    {label: 'Predicate', value: 'predicate'},
];

/**
 * Evaluates an expression or predicate against a sample message using the Camel eval-language dev console.
 * Everything typed into the form stays in this component's memory only.
 */
export class QwcCamelCoreExpressionEvaluator extends QwcHotReloadElement {
    jsonRpc = new JsonRpc(this);

    static styles = css`
        :host {
            display: flex;
            height: 100%;
            gap: var(--lumo-space-m);
            padding: var(--lumo-space-m);
            box-sizing: border-box;
        }

        .main {
            flex: 1;
            min-width: 0;
            display: flex;
            flex-direction: column;
            gap: var(--lumo-space-s);
            overflow: auto;
        }

        .toolbar {
            display: flex;
            flex-wrap: wrap;
            align-items: baseline;
            gap: var(--lumo-space-s);
        }

        .expression, .body {
            width: 100%;
            font-family: var(--lumo-font-family-monospace, monospace);
        }

        .expression {
            min-height: 6em;
        }

        .entries {
            display: flex;
            flex-direction: column;
            gap: var(--lumo-space-xs);
        }

        .entry {
            display: flex;
            gap: var(--lumo-space-xs);
            align-items: baseline;
        }

        .entry vaadin-text-field {
            flex: 1;
        }

        .hint {
            color: var(--lumo-secondary-text-color);
            font-size: var(--lumo-font-size-s);
        }

        .section-title {
            font-weight: bold;
            margin-top: var(--lumo-space-s);
        }

        .result {
            border: 1px solid var(--lumo-contrast-20pct);
            border-radius: var(--lumo-border-radius-m);
            padding: var(--lumo-space-s) var(--lumo-space-m);
        }

        .result.failed {
            border-color: var(--lumo-error-color);
            background: var(--lumo-error-color-10pct);
        }

        .result pre {
            margin: var(--lumo-space-xs) 0;
            white-space: pre-wrap;
            word-break: break-word;
            font-family: var(--lumo-font-family-monospace, monospace);
            font-size: var(--lumo-font-size-s);
        }

        .null {
            color: var(--lumo-secondary-text-color);
            font-style: italic;
        }

        .error-type {
            color: var(--lumo-error-text-color);
            font-weight: bold;
        }

        .functions {
            width: 20em;
            flex-shrink: 0;
            display: flex;
            flex-direction: column;
            gap: var(--lumo-space-xs);
            overflow: auto;
            border-left: 1px solid var(--lumo-contrast-10pct);
            padding-left: var(--lumo-space-m);
        }

        .functions ul {
            list-style: none;
            margin: 0;
            padding: 0;
        }

        .functions li {
            cursor: pointer;
            padding: var(--lumo-space-xs);
            border-radius: var(--lumo-border-radius-s);
        }

        .functions li:hover {
            background: var(--lumo-contrast-5pct);
        }

        .functions li code {
            font-size: var(--lumo-font-size-s);
            word-break: break-all;
        }

        .function-name {
            color: var(--lumo-secondary-text-color);
            font-size: var(--lumo-font-size-xs);
        }

        .capitalized {
            text-transform: capitalize;
        }
    `;

    static properties = {
        _info: {state: true},
        _simpleFunctions: {state: true},
        _language: {state: true},
        _mode: {state: true},
        _expression: {state: true},
        _body: {state: true},
        _headers: {state: true},
        _variables: {state: true},
        _resultType: {state: true},
        _result: {state: true},
        _evaluating: {state: true},
        _functionFilter: {state: true},
    };

    constructor() {
        super();
        this._info = null;
        this._simpleFunctions = null;
        this._language = 'simple';
        this._mode = 'expression';
        this._expression = '';
        this._body = '';
        this._headers = [];
        this._variables = [];
        this._resultType = '';
        this._result = null;
        this._evaluating = false;
        this._functionFilter = '';
    }

    connectedCallback() {
        super.connectedCallback();
        this.hotReload();
    }

    hotReload() {
        this.jsonRpc.getEvaluatorInfo().then(response => {
            this._info = JSON.parse(response.result);
            const languages = this._info.languages || [];
            if (languages.length > 0 && !languages.includes(this._language)) {
                this._language = languages.includes('simple') ? 'simple' : languages[0];
            }
        });
        this.jsonRpc.getSimpleFunctions().then(response => {
            this._simpleFunctions = JSON.parse(response.result);
        });
    }

    render() {
        if (!this._info) {
            return html`<div class="main">Loading...</div>`;
        }
        return html`
            <div class="main">
                <div class="toolbar">
                    <vaadin-select
                            label="Language"
                            .items="${(this._info.languages || []).map(l => ({label: l, value: l}))}"
                            .value="${this._language}"
                            @value-changed="${e => this._setLanguage(e.detail.value)}">
                    </vaadin-select>
                    <vaadin-select
                            label="Evaluate as"
                            .items="${MODES}"
                            .value="${this._mode}"
                            @value-changed="${e => this._setMode(e.detail.value)}">
                    </vaadin-select>
                    <vaadin-text-field
                            label="Result type"
                            placeholder="java.lang.String"
                            .value="${this._resultType}"
                            ?disabled=${this._mode === 'predicate'}
                            @value-changed="${e => this._resultType = e.detail.value}">
                    </vaadin-text-field>
                    <vaadin-button
                            theme="primary"
                            ?disabled=${this._evaluating || !this._expression.trim()}
                            @click="${this._evaluate}">
                        <vaadin-icon icon="font-awesome-solid:play" slot="prefix"></vaadin-icon>
                        Evaluate
                    </vaadin-button>
                </div>
                <vaadin-text-area
                        class="expression"
                        label="${this._mode === 'predicate' ? 'Predicate' : 'Expression'}"
                        helper-text="Press Ctrl+Enter (Cmd+Enter on macOS) to evaluate"
                        .value="${this._expression}"
                        @value-changed="${e => this._expression = e.detail.value}"
                        @keydown="${this._onExpressionKeyDown}">
                </vaadin-text-area>
                ${this._renderResult()}
                <vaadin-details summary="Sample message" opened>
                    <div class="hint">
                        The expression is evaluated against this message. Set the body, headers and variables that
                        the expression reads, for example with <code>\${body}</code>, <code>\${header.name}</code> or
                        <code>\${variable.name}</code>.
                    </div>
                    <vaadin-text-area
                            class="body"
                            label="Body"
                            .value="${this._body}"
                            @value-changed="${e => this._body = e.detail.value}">
                    </vaadin-text-area>
                    ${this._renderEntries('Headers', '_headers')}
                    ${this._renderEntries('Variables', '_variables')}
                </vaadin-details>
            </div>
            ${this._renderSimpleFunctions()}
        `;
    }

    _renderEntries(title, property) {
        const entries = this[property];
        return html`
            <div class="section-title">${title}</div>
            <div class="entries">
                ${entries.map((entry, index) => html`
                    <div class="entry">
                        <vaadin-text-field
                                placeholder="Name"
                                .value="${entry.key}"
                                @value-changed="${e => this._updateEntry(property, index, 'key', e.detail.value)}">
                        </vaadin-text-field>
                        <vaadin-text-field
                                placeholder="Value"
                                .value="${entry.value}"
                                @value-changed="${e => this._updateEntry(property, index, 'value', e.detail.value)}">
                        </vaadin-text-field>
                        <vaadin-button
                                theme="tertiary icon"
                                aria-label="Remove"
                                @click="${() => this._removeEntry(property, index)}">
                            <vaadin-icon icon="font-awesome-solid:trash"></vaadin-icon>
                        </vaadin-button>
                    </div>
                `)}
                <div>
                    <vaadin-button theme="tertiary small" @click="${() => this._addEntry(property)}">
                        <vaadin-icon icon="font-awesome-solid:plus" slot="prefix"></vaadin-icon>
                        Add
                    </vaadin-button>
                </div>
            </div>
        `;
    }

    _renderResult() {
        const result = this._result;
        if (!result) {
            return '';
        }
        if (result.status === 'success') {
            if (result.predicate && (result.result === 'true' || result.result === 'false')) {
                return html`
                    <div class="result">
                        Result:
                        <qui-badge level="${result.result === 'true' ? 'success' : 'contrast'}"><span>${result.result}</span></qui-badge>
                    </div>`;
            }
            return html`
                <div class="result">
                    Result:
                    ${result.result === undefined || result.result === null
                        ? html`<pre class="null">null</pre>`
                        : html`<pre>${result.result}</pre>`}
                </div>`;
        }
        const exception = result.exception || {};
        const stackTrace = this._unescape(exception.stackTrace);
        return html`
            <div class="result failed">
                <span class="error-type">${exception.type || 'Error'}</span>
                <pre>${exception.message ?? result.message ?? 'The expression could not be evaluated'}</pre>
                ${stackTrace ? html`
                    <vaadin-details summary="Stack trace">
                        <pre>${stackTrace}</pre>
                    </vaadin-details>` : ''}
            </div>`;
    }

    _renderSimpleFunctions() {
        if (this._language !== 'simple' || !this._simpleFunctions) {
            return '';
        }
        const filter = this._functionFilter.toLowerCase();
        const matches = text => text && text.toLowerCase().includes(filter);
        const functions = (this._simpleFunctions.functions || []).filter(fn => !filter
            || matches(fn.syntax) || matches(fn.displayName) || matches(fn.description));
        const custom = (this._simpleFunctions.customFunctions || [])
            .filter(name => !filter || matches(name))
            .map(name => ({syntax: '${' + name + '}', displayName: name}));

        // Group in catalog order, with the custom functions first
        const groups = new Map();
        if (custom.length > 0) {
            groups.set('custom', custom);
        }
        functions.forEach(fn => {
            const group = fn.group || 'other';
            if (!groups.has(group)) {
                groups.set(group, []);
            }
            groups.get(group).push(fn);
        });

        return html`
            <div class="functions">
                <vaadin-text-field
                        placeholder="Search functions"
                        clear-button-visible
                        .value="${this._functionFilter}"
                        @value-changed="${e => this._functionFilter = e.detail.value}">
                    <vaadin-icon slot="prefix" icon="font-awesome-solid:magnifying-glass"></vaadin-icon>
                </vaadin-text-field>
                ${this._simpleFunctions.error ? html`<span class="null">${this._simpleFunctions.error}</span>` : ''}
                ${[...groups.entries()].map(([group, items]) => html`
                    <div class="section-title capitalized">
                        ${group} <qui-badge small pill><span>${items.length}</span></qui-badge>
                    </div>
                    <ul>${items.map(fn => html`
                        <li title="${fn.description ?? ''}" @click="${() => this._insertAtCursor(fn.syntax)}">
                            <code>${fn.syntax}</code>
                            ${fn.displayName && fn.displayName !== fn.syntax
                                ? html`<div class="function-name">${fn.displayName}</div>` : ''}
                        </li>`)}
                    </ul>
                `)}
            </div>
        `;
    }

    _insertAtCursor(text) {
        const textArea = this.shadowRoot.querySelector('vaadin-text-area.expression');
        const input = textArea?.inputElement;
        const value = this._expression;
        const start = input ? input.selectionStart : value.length;
        const end = input ? input.selectionEnd : value.length;
        this._expression = value.slice(0, start) + text + value.slice(end);
        this.updateComplete.then(() => {
            if (input) {
                input.focus();
                input.setSelectionRange(start + text.length, start + text.length);
            }
        });
    }

    _setLanguage(language) {
        if (language !== this._language) {
            this._language = language;
            this._result = null;
        }
    }

    _setMode(mode) {
        if (mode !== this._mode) {
            this._mode = mode;
            this._result = null;
        }
    }

    _onExpressionKeyDown(e) {
        if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
            e.preventDefault();
            this._evaluate();
        }
    }

    _evaluate() {
        if (this._evaluating || !this._expression.trim()) {
            return;
        }
        this._evaluating = true;
        const predicate = this._mode === 'predicate';
        this.jsonRpc.evaluateExpression({
            'language': this._language,
            'expression': this._expression,
            'predicate': predicate,
            'body': this._body,
            'headers': this._toMap(this._headers),
            'variables': this._toMap(this._variables),
            'resultType': predicate ? '' : this._resultType,
        }).then(response => {
            this._result = {...JSON.parse(response.result), predicate};
        }).catch(error => {
            this._result = {
                status: 'failed',
                exception: {message: error?.error?.message ?? 'The evaluation request failed'},
            };
        }).finally(() => {
            this._evaluating = false;
        });
    }

    _toMap(entries) {
        const map = {};
        entries.filter(entry => entry.key.trim()).forEach(entry => map[entry.key.trim()] = entry.value);
        return map;
    }

    _addEntry(property) {
        this[property] = [...this[property], {key: '', value: ''}];
    }

    _removeEntry(property, index) {
        this[property] = this[property].filter((_, i) => i !== index);
    }

    _updateEntry(property, index, field, value) {
        const entries = [...this[property]];
        entries[index] = {...entries[index], [field]: value};
        this[property] = entries;
    }

    _unescape(value) {
        if (!value) {
            return '';
        }
        // The console JSON-escapes the stack trace text, so decode each escape sequence in a single pass
        const escapes = {'b': '\b', 'f': '\f', 'n': '\n', 'r': '\r', 't': '\t'};
        return value.replace(/\\(u[0-9a-fA-F]{4}|[\s\S])/g, (match, escape) => {
            if (escape.length === 5) {
                return String.fromCharCode(parseInt(escape.slice(1), 16));
            }
            return escapes[escape] ?? escape;
        });
    }
}

customElements.define('qwc-camel-core-expression-evaluator', QwcCamelCoreExpressionEvaluator);
