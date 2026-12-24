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
    var STOP_WORDS = {a: 1, an: 1, the: 1, to: 1, of: 1, in: 1, on: 1, for: 1, and: 1, or: 1, with: 1, is: 1,
        by: 1, as: 1, at: 1, from: 1, into: 1, how: 1, do: 1, i: 1};
    // Words that readers type, and the words the pages use for the same thing.
    var SYNONYMS = {backup: ['back up'], rollback: ['go back'], downgrade: ['go back'], undo: ['go back'],
        string: ['text'], array: ['list'], key: ['field'], property: ['field'], delete: ['remove'], without: ['no'],
        convert: ['change'], upgrade: ['migrate'], config: ['settings']};

    function escapeHtml(text) {
        return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/:/g, '&#58;');
    }

    function terms(query, exact) {
        var q = query.toLowerCase().replace(/\s+/g, ' ').trim();
        if (q === '') {
            return [];
        }
        if (exact) {
            return [q];
        }
        // Words such as "a" or "to" occur everywhere and would decide the ranking by accident.
        var words = q.split(' ').filter(function (word) { return !STOP_WORDS[word]; });
        return (words.length > 0 ? words : q.split(' ')).slice(0, 8);
    }

    function isWordAt(text, at, length) {
        var before = at === 0 ? ' ' : text.charAt(at - 1);
        var after = at + length >= text.length ? ' ' : text.charAt(at + length);
        // A plural counts as the word: "graph" matches "graphs", and "fix" matches "fixes".
        ['s', 'es'].forEach(function (ending) {
            if (text.substr(at + length, ending.length) === ending) {
                var next = text.charAt(at + length + ending.length) || ' ';
                after = /[a-z0-9_]/.test(next) ? after : next;
            }
        });
        return !/[a-z0-9_]/.test(before) && !/[a-z0-9_]/.test(after);
    }

    function fieldScore(text, term, substringScore, wordScore) {
        var at = text.indexOf(term);
        if (at < 0 && term.length > 3 && term.charAt(term.length - 1) === 's') {
            // A plural query term also finds the singular: "files" finds "file".
            term = term.slice(0, -1);
            at = text.indexOf(term);
        }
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

    function occurrences(text, term) {
        var count = 0;
        var at = text.indexOf(term);
        while (at >= 0 && count < 5) {
            count++;
            at = text.indexOf(term, at + term.length);
        }
        return Math.max(1, count);
    }

    function termScore(record, term) {
        return Math.max(
            fieldScore(record.t, term, 40, 100),
            fieldScore(record.m, term, 10, 20),
            fieldScore(record.c, term, 1, 3) * Math.min(5, occurrences(record.c, term)));
    }

    function score(record, queryTerms) {
        // A record must contain at least half of the query terms; each matched term counts before any field weight,
        // and a term in the title counts twice.
        var total = 0;
        var matched = 0;
        var inTitle = 0;
        for (var i = 0; i < queryTerms.length; i++) {
            var term = queryTerms[i];
            var best = termScore(record, term);
            if (Object.prototype.hasOwnProperty.call(SYNONYMS, term)) {
                // The typed word itself wins over an equally good synonym.
                SYNONYMS[term].forEach(function (other) {
                    best = Math.max(best, termScore(record, other) * 0.9);
                });
            }
            if (best > 0) {
                matched++;
                // Below 90, the word (or its synonym) does not stand in the title as a whole word.
                inTitle += best >= 90 ? 1 : 0;
                total += best;
            }
        }
        if (matched === 0 || matched * 2 < queryTerms.length) {
            return 0;
        }
        return (matched + inTitle) * 10000 + total;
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

    function chapterRank(record) {
        var url = String(record.url || '');
        // The glossary answers lookups; for other words it ranks after the pages that explain the topic.
        if (url.indexOf('glossary.html') === 0) {
            return 2;
        }
        return url.indexOf('#') >= 0 ? 1 : 0;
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
                if (s > 0 && /^glossary\.html/.test(String(record.url || ''))) {
                    // The glossary repeats every term in one place; it answers a word search only when nothing else does.
                    s = Math.floor(s / 4);
                }
                if (s > 0) {
                    found.push({score: s, order: i, record: record});
                }
            }
        }
        // On equal score a whole page ranks before a chapter, and the closer (shorter) title first.
        found.sort(function (a, b) {
            var byRank = chapterRank(a.record) - chapterRank(b.record);
            var byScore = b.score - a.score;
            return (byScore || byRank)
                || a.record.title.length - b.record.title.length || a.order - b.order;
        });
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
