// Merges a transferred copy with the data on this device. Everything happens in this browser.
(function () {
    const LISTS = ['accounts', 'trades', 'orders', 'cashFlows', 'analyses', 'dailyPlans'];
    const OWN_SETTINGS = ['lastAccountId', 'lastPair']; // stay different on each device

    // ---- Merging (no browser needed, so it can be tested on its own) ----

    /** The same text for the same content, whatever the order of records and fields. */
    function canonical(value) {
        if (Array.isArray(value)) {
            const items = value.map(canonical);
            if (value.length && value[0] && typeof value[0] === 'object' && 'id' in value[0]) items.sort();
            return '[' + items.join(',') + ']';
        }
        if (value && typeof value === 'object') {
            return '{' + Object.keys(value).sort().map(k => JSON.stringify(k) + ':' + canonical(value[k])).join(',') + '}';
        }
        return JSON.stringify(value === undefined ? null : value);
    }
    const same = (a, b) => canonical(a) === canonical(b);
    const plain = value => value && typeof value === 'object' && !Array.isArray(value);

    /** Field by field: a side that did not change gives way; if both changed, [mineWins] decides. */
    function mergeFields(base, mine, theirs, mineWins) {
        if (same(mine, theirs)) return mine;
        if (base !== undefined) {
            if (same(mine, base)) return theirs;
            if (same(theirs, base)) return mine;
        }
        if (plain(mine) && plain(theirs)) {
            const out = {};
            for (const key of new Set([...Object.keys(mine), ...Object.keys(theirs)])) {
                out[key] = mergeFields(plain(base) ? base[key] : undefined, mine[key], theirs[key], mineWins);
            }
            return out;
        }
        return mineWins ? mine : theirs;
    }

    const byId = list => new Map((list || []).map(r => [r.id, r]));

    function mergeList(base, mine, theirs) {
        const b = byId(base), m = byId(mine), t = byId(theirs);
        const out = [];
        for (const id of new Set([...m.keys(), ...t.keys()])) {
            const before = b.get(id), a = m.get(id), z = t.get(id);
            // Known before and now missing on one side: it was deleted there, and stays deleted.
            if (before && (!a || !z)) continue;
            if (!a || !z) out.push(a || z);
            else out.push(mergeFields(before, a, z, a.updatedAt >= z.updatedAt));
        }
        return out;
    }

    /** On a first merge, records entered on both devices (for example from the same CSV) count once. */
    function dropTwins(mine, theirs, key) {
        const ids = new Set(theirs.map(r => r.id));
        const mineIds = new Set(mine.map(r => r.id));
        const spare = new Map();
        for (const r of mine) if (!ids.has(r.id)) spare.set(key(r), (spare.get(key(r)) || 0) + 1);
        return theirs.filter(r => {
            if (mineIds.has(r.id) || !spare.get(key(r))) return true;
            spare.set(key(r), spare.get(key(r)) - 1);
            return false;
        });
    }

    /** Accounts of the same name become one, and their records move to it. */
    function joinAccounts(data) {
        const kept = new Map();
        const moved = new Map();
        const accounts = [];
        for (const account of [...data.accounts].sort((x, y) => x.id < y.id ? -1 : 1)) {
            const name = account.name.trim().toLowerCase();
            const first = kept.get(name);
            if (!first) { kept.set(name, account); accounts.push(account); continue; }
            if (first.type === account.type) {
                moved.set(account.id, first.id);
                if (account.updatedAt > first.updatedAt) {
                    const joined = Object.assign({}, account, { id: first.id });
                    accounts[accounts.indexOf(first)] = joined;
                    kept.set(name, joined);
                }
            } else {
                accounts.push(Object.assign({}, account, { name: account.name + ' (' + account.type + ')' }));
            }
        }
        if (!moved.size) return Object.assign(data, { accounts });
        const id = old => moved.get(old) || old;
        const plan = r => Object.assign({}, r, { plan: Object.assign({}, r.plan, { accountId: id(r.plan.accountId) }) });
        return Object.assign(data, {
            accounts,
            trades: data.trades.map(plan),
            orders: data.orders.map(plan),
            cashFlows: data.cashFlows.map(r => Object.assign({}, r, { accountId: id(r.accountId) })),
        });
    }

    function onePer(list, key) {
        const found = new Map();
        for (const r of list) {
            const other = found.get(key(r));
            if (!other || r.updatedAt > other.updatedAt || (r.updatedAt === other.updatedAt && r.id < other.id)) found.set(key(r), r);
        }
        return [...found.values()];
    }

    const tradeKey = t => canonical([t.plan.date, t.plan.accountId, t.plan.pair, t.plan.timeframe, t.direction || t.type, t.plan.entry, t.plan.lotSize, t.profitLoss]);
    const cashKey = c => canonical([c.date, c.accountId, c.type, c.amount]);

    /** [base] is what both sides had before, or null for a first merge. */
    function merge(base, mine, theirs) {
        if (!base) {
            // Accounts first, so the same trade on both sides is recognised.
            const all = [...mine.accounts, ...theirs.accounts];
            const names = new Map();
            for (const a of [...all].sort((x, y) => x.id < y.id ? -1 : 1)) {
                const k = a.name.trim().toLowerCase() + '/' + a.type;
                if (!names.has(k)) names.set(k, a.id);
            }
            const home = new Map(all.map(a => [a.id, names.get(a.name.trim().toLowerCase() + '/' + a.type)]));
            const move = data => {
                const id = old => home.get(old) || old;
                const plan = r => Object.assign({}, r, { plan: Object.assign({}, r.plan, { accountId: id(r.plan.accountId) }) });
                return Object.assign({}, data, {
                    accounts: data.accounts.map(a => Object.assign({}, a, { id: id(a.id) })),
                    trades: data.trades.map(plan),
                    orders: data.orders.map(plan),
                    cashFlows: data.cashFlows.map(r => Object.assign({}, r, { accountId: id(r.accountId) })),
                });
            };
            mine = move(mine);
            theirs = move(theirs);
            theirs = Object.assign({}, theirs, {
                trades: dropTwins(mine.trades, theirs.trades, tradeKey),
                orders: dropTwins(mine.orders, theirs.orders, tradeKey),
                cashFlows: dropTwins(mine.cashFlows, theirs.cashFlows, cashKey),
            });
        }
        let out = {};
        for (const name of LISTS) out[name] = mergeList(base && base[name], mine[name], theirs[name]);
        // Lists and sessions: a change wins over no change; on a first merge this device's are kept.
        out.settings = mergeFields(base ? base.settings : undefined, mine.settings, theirs.settings, true);
        for (const key of OWN_SETTINGS) out.settings[key] = mine.settings[key];
        // A record added for an account that the other side deleted brings the account back.
        const have = new Set(out.accounts.map(a => a.id));
        const need = [...out.trades, ...out.orders].map(r => r.plan.accountId).concat(out.cashFlows.map(r => r.accountId));
        for (const id of new Set(need)) {
            if (have.has(id)) continue;
            const found = [mine, theirs, base].filter(Boolean).map(d => d.accounts.find(a => a.id === id)).find(Boolean);
            if (found) out.accounts.push(found);
        }
        out = joinAccounts(out);
        out.analyses = onePer(out.analyses, r => canonical([r.date, r.pair, r.timeframe]));
        out.dailyPlans = onePer(out.dailyPlans, r => canonical([r.date, r.pair]));
        return out;
    }

    const count = data => LISTS.reduce((n, name) => n + data[name].length, 0);
    if (typeof module !== 'undefined') { module.exports = { merge, canonical }; return; }

    // ---- The app's side ----

    const KIT = window.fxKit;
    let app = null; // { read, apply } once the app has loaded its data

    const sleep = ms => new Promise(r => setTimeout(r, ms));
    const local = () => { const text = app && app.read(); return text ? JSON.parse(text) : null; };

    /** Writes [next] if the data is still [seen]; true once the app holds it. */
    async function put(seen, next, keepSnapshot) {
        app.apply(JSON.stringify(seen), JSON.stringify(next), keepSnapshot);
        const wanted = canonical(next);
        for (let i = 0; i < 50; i++) {
            await sleep(100);
            if (canonical(local()) === wanted) return true;
        }
        return false;
    }

    // ---- Screens ----

    function screen(title) {
        if (document.getElementById('fx-transfer')) return null;
        const root = KIT.overlay();
        const box = KIT.element('div', { className: 'box' }, root);
        KIT.element('h2', { textContent: title }, box);
        const body = KIT.element('div', {}, box);
        const status = KIT.element('p', { className: 'status' }, box);
        status.setAttribute('role', 'status');
        const close = KIT.element('button', { textContent: 'Close' }, box);
        close.onclick = () => root.remove();
        document.documentElement.appendChild(root);
        return { root, body, say: text => { status.textContent = text; } };
    }

    /** A button that shows its own errors and cannot be tapped twice. */
    function action(view, parent, label, run) {
        const button = KIT.element('button', { textContent: label }, parent);
        button.onclick = async () => {
            button.disabled = true;
            view.say('Working…');
            try { await run(); } catch (e) { view.say('Transfer failed: ' + e.message); }
            button.disabled = false;
        };
        return button;
    }

    /** Merge or replace, with what each side holds. */
    function choose(view, body, mine, theirs, done) {
        const summary = d => d.accounts.length + ' accounts, ' + d.trades.length + ' trades, ' + (count(d) - d.accounts.length - d.trades.length) + ' other records';
        KIT.element('p', { textContent: 'This device: ' + summary(mine) + '.' }, body);
        KIT.element('p', { textContent: 'Received: ' + summary(theirs) + '.' }, body);
        KIT.element('p', { textContent: 'Merge keeps both. Accounts with the same name become one. Replace removes what is on this device. A snapshot is saved first.' }, body);
        action(view, body, 'Merge', () => done('merge'));
        action(view, body, 'Replace this device', async () => {
            if (!confirm('Replace everything on this device with the received data?')) return view.say('');
            await done('replace');
        });
    }

    /** Called with a transferred backup; [onReplace] is the app's own restore with its preview. */
    async function received(text, onReplace) {
        // A scanned code can arrive before the app has loaded its data.
        for (let i = 0; i < 100 && !app; i++) await sleep(100);
        const mine = local();
        let theirs = null;
        try { theirs = JSON.parse(text).data; } catch (e) { /* the app reports what is wrong with it */ }
        if (!mine || !theirs || count(mine) === 0) return onReplace(text);
        const view = screen('Data received');
        choose(view, view.body, mine, theirs, async how => {
            if (how === 'replace') {
                if (!(await put(mine, theirs, true))) throw new Error('Could not save. Try again.');
            } else if (!(await put(local(), merge(null, local(), theirs), true))) {
                throw new Error('Could not save. Try again.');
            }
            view.body.textContent = '';
            view.say('Transfer successful.');
        });
    }

    // Device sync was removed: forget the old link.
    try { indexedDB.deleteDatabase('fxsync'); } catch (e) { /* nothing to remove */ }

    window.fxSync = {
        received,
        bind(read, apply) { app = { read, apply }; },
    };
})();
