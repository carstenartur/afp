// SPDX-License-Identifier: MIT
'use strict';
const search = document.querySelector('.search');
const query = document.querySelector('#query');
const results = document.querySelector('#results');
const list = document.querySelector('#matches');
const statusLine = results.querySelector('[role=status]');
let index;
let pending;
search.hidden = false;

async function showMatches() {
    const terms = query.value.trim().toLowerCase().split(/\s+/).filter(Boolean);
    results.hidden = !terms.length;
    list.replaceChildren();
    if (!terms.length) return;
    if (!index) {
        statusLine.textContent = 'Loading the search index…';
        try {
            pending ??= fetch('search.json').then(response => response.json());
            const data = await pending;
            index = data.map(([url, name, heading, body]) => ({
                url, name, heading, body,
                title: (name + ' ' + heading).toLowerCase(),
                text: body.toLowerCase()
            }));
        } catch {
            pending = undefined;
            statusLine.textContent = 'Search is unavailable. Use the guide index below.';
            return;
        }
        if (!results.hidden) showMatches();
        return;
    }
    const matches = [];
    for (const entry of index) {
        if (!terms.every(term => entry.title.includes(term) || entry.text.includes(term))) continue;
        const weight = terms.reduce((n, term) => n + Number(entry.title.includes(term)), 0);
        matches.push({entry, weight});
    }
    matches.sort((a, b) => b.weight - a.weight);
    statusLine.textContent = matches.length
        ? matches.length + (matches.length === 1 ? ' section' : ' sections')
        : 'No matches. Try a field ID, method or format.';
    for (const {entry} of matches) {
        const link = document.createElement('a');
        link.href = entry.url;
        link.textContent = entry.name + ' · ' + entry.heading;
        const start = Math.max(0, entry.text.indexOf(terms[0]) - 40);
        const excerpt = document.createElement('span');
        excerpt.textContent = (start ? '…' : '') + entry.body.slice(start, start + 130)
            + (entry.body.length > start + 130 ? '…' : '');
        link.append(excerpt);
        list.append(link);
    }
    results.scrollTop = 0;
}

query.addEventListener('input', showMatches);
query.addEventListener('focus', showMatches);
list.addEventListener('click', () => { results.hidden = true; });
document.addEventListener('click', event => {
    if (!search.contains(event.target)) results.hidden = true;
});
search.addEventListener('focusout', event => {
    if (event.relatedTarget && !search.contains(event.relatedTarget)) results.hidden = true;
});
document.addEventListener('keydown', event => {
    if (event.ctrlKey || event.altKey || event.metaKey) return;
    const here = document.activeElement;
    if (event.key === '/' && here !== query) {
        event.preventDefault();
        query.select();
        query.focus();
    } else if (event.key === 'Escape' && search.contains(here)) {
        event.preventDefault();
        query.focus();
        results.hidden = true;
    } else if (!results.hidden && search.contains(here)) {
        if (event.key === 'ArrowDown') {
            event.preventDefault();
            (here === query ? list.firstElementChild : here.nextElementSibling)?.focus();
        } else if (event.key === 'ArrowUp') {
            event.preventDefault();
            (here.previousElementSibling || query).focus();
        } else if (event.key === 'Enter' && here === query) {
            event.preventDefault();
            list.firstElementChild?.click();
        }
    }
});

const current = document.querySelector('[aria-current]');
if (current && matchMedia('(min-width: 53.01rem)').matches) {
    document.querySelector('#menu').scrollTop = Math.max(0, current.offsetTop - 130);
}
if (navigator.clipboard) {
    for (const block of document.querySelectorAll('pre > code')) {
        const button = document.createElement('button');
        button.className = 'copy';
        button.textContent = 'Copy';
        button.addEventListener('click', async () => {
            try {
                await navigator.clipboard.writeText(block.textContent);
                button.textContent = 'Copied';
            } catch {
                button.textContent = 'Select text to copy';
            }
            setTimeout(() => { button.textContent = 'Copy'; }, 2000);
        });
        block.before(button);
    }
}
