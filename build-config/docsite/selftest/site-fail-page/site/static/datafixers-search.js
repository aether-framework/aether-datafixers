/*
 * Copyright (c) 2026 Splatgames.de Software and Contributors
 * Licensed under the Apache License, Version 2.0. See LICENSE.
 *
 * Offline search for the documentation site. The front end asks its search endpoint with fetch();
 * this script answers that one request from static/search-index.json, so no server is involved.
 */
(function (root) {
    'use strict';

    var ENDPOINT = 'datafixers-search';
    var INDEX_URL = 'static/search-index.json';
    var SNIPPET_WORDS = 25;

    function escapeHtml(text) {
        return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/:/g, '&#58;');
    }

    function terms(query, exact) {
        var q = query.toLowerCase().replace(/\s+/g, ' ').trim();
        if (q === '') {
            return [];
        }
        return exact ? [q] : q.split(' ').slice(0, 8);
    }

    function isWordAt(text, at, length) {
        var before = at === 0 ? ' ' : text.charAt(at - 1);
        var after = at + length >= text.length ? ' ' : text.charAt(at + length);
        return !/[a-z0-9_]/.test(before) && !/[a-z0-9_]/.test(after);
    }

    function fieldScore(text, term, substringScore, wordScore) {
        var at = text.indexOf(term);
        if (at < 0) {
            return 0;
        }
        while (at >= 0) {
            if (isWordAt(text, at, term.length)) {
                return wordScore;
            }
            at = text.indexOf(term, at + 1);
        }
        return substringScore;
    }

    function score(record, queryTerms) {
        var total = 0;
        for (var i = 0; i < queryTerms.length; i++) {
            var term = queryTerms[i];
            var best = Math.max(
                fieldScore(record.t, term, 40, 100),
                fieldScore(record.m, term, 10, 20),
                fieldScore(record.c, term, 1, 3));
            if (best === 0) {
                return 0;
            }
            total += best;
        }
        return total;
    }

    function highlight(text, queryTerms) {
        var lower = text.toLowerCase();
        var marks = [];
        for (var i = 0; i < queryTerms.length; i++) {
            var at = lower.indexOf(queryTerms[i]);
            if (at >= 0) {
                marks.push([at, at + queryTerms[i].length]);
            }
        }
        marks.sort(function (a, b) { return a[0] - b[0]; });
        var out = '';
        var pos = 0;
        for (var j = 0; j < marks.length; j++) {
            if (marks[j][0] < pos) {
                continue;
            }
            out += escapeHtml(text.slice(pos, marks[j][0]))
                + '<em>' + escapeHtml(text.slice(marks[j][0], marks[j][1])) + '</em>';
            pos = marks[j][1];
        }
        return out + escapeHtml(text.slice(pos));
    }

    function snippet(content, queryTerms) {
        var lower = content.toLowerCase();
        var at = -1;
        for (var i = 0; i < queryTerms.length && at < 0; i++) {
            at = lower.indexOf(queryTerms[i]);
        }
        var start = 0;
        if (at > 0) {
            var before = content.slice(0, at).split(' ');
            start = Math.max(0, at - before.slice(-8).join(' ').length);
        }
        var words = content.slice(start).split(' ');
        var text = words.slice(0, SNIPPET_WORDS).join(' ');
        return (start > 0 ? '… ' : '') + highlight(text, queryTerms)
            + (words.length > SNIPPET_WORDS ? ' …' : '');
    }

    function search(index, query, exact, maxHits) {
        var queryTerms = terms(String(query || ''), exact === true);
        var found = [];
        if (queryTerms.length > 0) {
            for (var i = 0; i < index.length; i++) {
                var record = index[i];
                var lowered = {
                    t: record.title.toLowerCase(),
                    m: record.page.toLowerCase(),
                    c: record.text.toLowerCase()
                };
                var s = score(lowered, queryTerms);
                if (s > 0) {
                    found.push({score: s, order: i, record: record});
                }
            }
        }
        found.sort(function (a, b) { return b.score - a.score || a.order - b.order; });
        var limit = maxHits > 0 ? maxHits : 75;
        var hits = [];
        for (var j = 0; j < found.length && j < limit; j++) {
            var r = found[j].record;
            hits.push({
                objectID: r.id,
                url: r.url,
                pageTitle: r.title,
                mainTitle: r.page,
                breadcrumbs: r.crumbs,
                _highlightResult: {
                    pageTitle: {value: highlight(r.title, queryTerms)},
                    parent: {value: r.parent}
                },
                _snippetResult: {content: {value: snippet(r.text, queryTerms)}}
            });
        }
        return {hits: hits, nbHits: found.length, queryID: ''};
    }

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = {search: search};
        return;
    }

    var nativeFetch = root.fetch.bind(root);
    var loading = null;

    root.fetch = function (input, init) {
        var url = typeof input === 'string' ? input : '';
        var mark = url.indexOf('?');
        var path = mark < 0 ? url : url.slice(0, mark);
        if (path !== ENDPOINT) {
            return nativeFetch(input, init);
        }
        var params = new URLSearchParams(mark < 0 ? '' : url.slice(mark + 1));
        if (loading === null) {
            loading = nativeFetch(INDEX_URL).then(function (response) {
                if (!response.ok) {
                    throw new Error('search index: HTTP ' + response.status);
                }
                return response.json();
            });
        }
        return loading.then(function (index) {
            var result = search(index, params.get('query'), params.get('isExactSearch') === 'true',
                parseInt(params.get('maxHits'), 10));
            return new Response(JSON.stringify(result), {
                status: 200,
                headers: {'Content-Type': 'application/json'}
            });
        });
    };
}(typeof window !== 'undefined' ? window : globalThis));
