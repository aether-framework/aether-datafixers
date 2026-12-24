#!/usr/bin/env node
// Copyright (c) 2026 Splatgames.de Software and Contributors
// Licensed under the Apache License, Version 2.0. See LICENSE.
'use strict';

// Usage: search-test.js [<index.json> [<cases.tsv>]]
// Without an index the test runs on records of its own. The second argument replaces search-cases.tsv.

const fs = require('fs');
const path = require('path');

const root = path.resolve(__dirname, '..', '..');
const search = require(path.join(root, 'docs', 'cfg', 'static', 'datafixers-search.js')).search;

function fail(message) {
    throw new Error(message);
}

function fixtureIndex() {
    return [
        {
            id: 'home',
            url: 'home.html',
            title: 'Aether Datafixers',
            page: 'Aether Datafixers',
            crumbs: 'Get started',
            parent: '',
            text: 'Load data that an older version of your application wrote.'
        },
        {
            id: 'install',
            url: 'install.html',
            title: 'Add Datafixers to a project',
            page: 'Add Datafixers to a project',
            crumbs: 'Get started',
            parent: '',
            text: 'Declare one dependency and load the first file.'
        },
        {
            id: 'which-fixes-run',
            url: 'which-fixes-run.html#gaps',
            title: 'Gaps between versions',
            page: 'Which fixes run',
            crumbs: 'Change your data',
            parent: 'Which fixes run',
            text: 'A data version without a fix is skipped. A literal <script> is escaped.'
        },
        {
            id: 'glossary',
            url: 'glossary.html',
            title: 'Glossary',
            page: 'Glossary',
            crumbs: 'Reference',
            parent: '',
            text: 'Look up the terms, such as data version, and definitions.'
        }
    ];
}

function readIndex(argument) {
    if (!argument) {
        return fixtureIndex();
    }
    const file = path.resolve(argument);
    const value = JSON.parse(fs.readFileSync(file, 'utf8'));
    if (!Array.isArray(value)) {
        fail('search index must be a JSON array');
    }
    return value;
}

function firstUrl(index, query, exact) {
    const result = search(index, query, exact === true, 75);
    return result.hits.length === 0 ? null : result.hits[0].url;
}

function testCases(index, argument) {
    const file = argument ? path.resolve(argument) : path.join(__dirname, 'search-cases.tsv');
    const name = path.basename(file);
    const lines = fs.readFileSync(file, 'utf8').trimEnd().split('\n');
    if (lines.shift() !== 'query\texpected first url') {
        fail(`${name} has an unexpected header`);
    }
    for (const [number, line] of lines.entries()) {
        if (!line) {
            continue;
        }
        const cells = line.split('\t');
        if (cells.length !== 2) {
            fail(`${name}:${number + 2}: expected two cells`);
        }
        // A case whose page is missing from a built site is a broken page: that fails. A case whose page exists but
        // ranks below the first three hits is a ranking question: it is reported as a warning, not a failure.
        const page = cells[1].split('#')[0];
        const exists = index.some(record => record.url.split('#')[0] === page);
        if (!exists) {
            if (builtIndex) {
                fail(`${cells[0]}: expected page ${page} is not in the site`);
            }
            continue;
        }
        const top = search(index, cells[0], false, 3).hits.map(hit => hit.url);
        const found = top.some(url => url === cells[1] || (!cells[1].includes('#') && url.startsWith(cells[1] + '#')));
        if (!found) {
            rankingWarnings.push(`${cells[0]}: expected ${cells[1]} among the first three hits, got ${top.join(', ')}`);
        }
    }
}

const builtIndex = process.argv.length > 2;
const rankingWarnings = [];

function testEmptyUnknownAndEscaping(index) {
    if (search(index, '', false, 75).hits.length !== 0) {
        fail('empty query returned a hit');
    }
    if (search(index, 'zzzzqqqq', false, 75).hits.length !== 0) {
        fail('unknown query returned a hit');
    }
    const scriptResult = search(index, '<script>', false, 75);
    for (const hit of scriptResult.hits) {
        const values = [hit._highlightResult.pageTitle.value, hit._snippetResult.content.value];
        if (values.some((value) => value.includes('<script'))) {
            fail('search result contains an unescaped script tag');
        }
    }
}

function testExactMode(index) {
    // A phrase every built site has: the glossary is generated and defines it.
    const phrase = 'data version';
    if (search(index, phrase, true, 75).hits.length === 0) {
        fail('exact phrase returned no hit');
    }
    // The words in another order are no match. Prose may hold them by chance, so every hit must show the phrase itself.
    const reversed = 'version data';
    const byId = new Map(index.map(record => [record.id, record]));
    for (const hit of search(index, reversed, true, 75).hits) {
        const record = byId.get(hit.objectID);
        if (![record.title, record.page, record.text].some(value => value.toLowerCase().includes(reversed))) {
            fail(`exact search returned ${hit.url} without the phrase`);
        }
    }
}

function main() {
    const index = readIndex(process.argv[2]);
    testCases(index, process.argv[3]);
    testEmptyUnknownAndEscaping(index);
    testExactMode(index);
    for (const warning of rankingWarnings) {
        console.log(`search-test: warning: ${warning}`);
    }
    console.log(`search-test: passed ${index.length} records, ${rankingWarnings.length} ranking warnings`);
}

main();
