// Keeps linked devices the same, and merges a transferred copy. Everything is merged and
// encrypted here; the relay only stores one unreadable block per group of linked devices.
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

    /** [base] is what both sides had at the last sync, or null for a first merge. */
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
    const losesRecords = (from, to) => LISTS.some(name => {
        const ids = byId(to[name]);
        return from[name].some(r => !ids.has(r.id));
    });
    /** Settings that stay on each device are not part of what is compared. */
    function shared(data) {
        const settings = Object.assign({}, data.settings);
        for (const key of OWN_SETTINGS) delete settings[key];
        return Object.assign({}, data, { settings });
    }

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

    function database() {
        return new Promise((resolve, reject) => {
            const open = indexedDB.open('fxsync', 1);
            open.onupgradeneeded = () => open.result.createObjectStore('kv');
            open.onsuccess = () => resolve(open.result);
            open.onerror = () => reject(open.error);
        });
    }
    async function stored(value) {
        const db = await database();
        return new Promise((resolve, reject) => {
            const tx = db.transaction('kv', value === undefined ? 'readonly' : 'readwrite');
            const store = tx.objectStore('kv');
            const request = value === undefined ? store.get('group') : value === null ? store.delete('group') : store.put(value, 'group');
            tx.oncomplete = () => { db.close(); resolve(value === undefined ? request.result || null : value); };
            tx.onerror = () => { db.close(); reject(tx.error); };
        });
    }

    function deviceName() {
        const agent = navigator.userAgent;
        const browser = /Edg\//.test(agent) ? 'Edge' : /Firefox\//.test(agent) ? 'Firefox' : /Chrome\//.test(agent) ? 'Chrome' : /Safari\//.test(agent) ? 'Safari' : 'Browser';
        const system = /Android/.test(agent) ? 'Android' : /iPhone|iPad/.test(agent) ? 'iOS' : /Windows/.test(agent) ? 'Windows' : /Mac/.test(agent) ? 'Mac' : /Linux/.test(agent) ? 'Linux' : 'device';
        return browser + ' on ' + system;
    }

    /** The group's block on the relay: { version, value }, or null if there is none. */
    async function fetchGroup(code, known) {
        const { name, key } = await KIT.derive(code, 'fxjournal-sync-1');
        const response = await KIT.call('/s/' + name + (known ? '?v=' + known : ''), {});
        if (response.status === 304) return { version: known, value: null, name, key };
        if (response.status === 404) return null;
        if (!response.ok) throw new Error('Sync is not available now.');
        const bytes = new Uint8Array(await response.arrayBuffer());
        return { version: Number(response.headers.get('X-Version')), value: JSON.parse(await KIT.open(key, bytes)), name, key };
    }

    /** False when another device wrote first. */
    async function storeGroup(group, value) {
        const body = await KIT.seal(group.key, JSON.stringify(value));
        const response = await KIT.call('/s/' + group.name, { method: 'PUT', body, headers: { 'If-Version': String(group.version) } });
        if (response.status === 412) return false;
        if (response.status === 413) throw new Error('The journal is too large to sync.');
        if (!response.ok) throw new Error('Sync is not available now.');
        group.version = Number(response.headers.get('X-Version'));
        return true;
    }

    let busy = false;
    let state = 'Not linked';
    let devices = null;
    const watchers = new Set();
    const tell = text => { if (text) state = text; watchers.forEach(w => w()); };

    /** One round: fetch, merge, write here, write there. */
    async function sync(look) {
        if (busy || !app || !window.navigator.onLine) return;
        busy = true;
        try {
            const config = await stored();
            if (!config) return;
            let mine = local();
            if (!mine) return;
            const changedHere = !same(shared(mine), shared(config.base));
            // Nothing new here: ask the relay only now and then.
            if (!changedHere && !look) return;
            let group = await fetchGroup(config.code, changedHere || !devices ? 0 : config.version);
            if (!group) {
                await stored(null);
                devices = null;
                return tell('The sync group has ended. This device is no longer linked.');
            }
            if (!group.value) return tell('Up to date');
            const value = group.value;
            if (value.removed.includes(config.device)) {
                await stored(null);
                devices = null;
                return tell('This device was removed from sync. Its data stays here.');
            }
            mine = local();
            // A browser that lost its records must not delete them everywhere.
            const lost = count(mine) === 0 && count(config.base) > 0;
            const merged = lost ? Object.assign({}, value.data, { settings: mine.settings }) : merge(config.base, mine, value.data);
            if (!same(shared(merged), shared(mine)) && !(await put(mine, merged, losesRecords(mine, merged)))) return;
            const me = value.devices[config.device];
            const news = !same(shared(merged), shared(value.data)) || !me || Date.now() - me.seen > 10 * 60 * 1000;
            if (news) {
                value.data = merged;
                value.devices[config.device] = { name: deviceName(), seen: Date.now() };
                if (!(await storeGroup(group, value))) return; // the next round starts again
            }
            devices = value.devices;
            await stored(Object.assign(config, { base: merged, version: group.version }));
            tell('Up to date');
        } catch (e) {
            tell(e.message || 'Sync failed.');
        } finally {
            busy = false;
        }
    }

    /** Waits for a running round, so two changes of the link never cross. */
    async function alone(task) {
        while (busy) await sleep(100);
        busy = true;
        try { return await task(); } finally { busy = false; }
    }

    /** A new group that holds this device's data. */
    const start = () => alone(async () => {
        const mine = local();
        if (!mine || count(mine) === 0) throw new Error('Add an account first, then start sync.');
        const code = KIT.random(16);
        const { name, key } = await KIT.derive(code, 'fxjournal-sync-1');
        const device = KIT.random(12);
        const group = { name, key, version: 0 };
        const value = { data: mine, devices: { [device]: { name: deviceName(), seen: Date.now() } }, removed: [] };
        if (!(await storeGroup(group, value))) throw new Error('Try again.');
        await stored({ code, device, version: group.version, base: mine });
        devices = value.devices;
        tell('Up to date');
    });

    /** [how] is 'merge' or 'replace'. */
    const join = (code, how) => alone(async () => {
        const group = await fetchGroup(code, 0);
        if (!group) throw new Error('No sync group with this code.');
        const mine = local();
        const value = group.value;
        const next = how === 'replace'
            ? Object.assign({}, value.data, { settings: Object.assign({}, value.data.settings, { lastAccountId: null, lastPair: null }) })
            : merge(null, mine, value.data);
        if (!(await put(mine, next, true))) throw new Error('The data here changed meanwhile. Try again.');
        const device = KIT.random(12);
        value.data = next;
        value.devices[device] = { name: deviceName(), seen: Date.now() };
        if (!(await storeGroup(group, value))) throw new Error('Another device was syncing. Try again.');
        await stored({ code, device, version: group.version, base: next });
        devices = value.devices;
        tell('Up to date');
    });

    /** Removes [device] from the group; this device keeps its data. */
    const remove = device => alone(async () => {
        const config = await stored();
        if (!config) return;
        for (let tries = 0; tries < 4; tries++) {
            const group = await fetchGroup(config.code, 0);
            if (!group) break;
            delete group.value.devices[device];
            if (!group.value.removed.includes(device)) group.value.removed.push(device);
            if (Object.keys(group.value.devices).length === 0) {
                await KIT.call('/s/' + group.name, { method: 'DELETE' });
            } else if (!(await storeGroup(group, group.value))) {
                continue;
            }
            devices = group.value.devices;
            break;
        }
        if (device === config.device) {
            await stored(null);
            devices = null;
            tell('Not linked');
        } else {
            tell('Device removed');
        }
    });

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
            try { await run(); } catch (e) { view.say(e.message); }
            button.disabled = false;
        };
        return button;
    }

    const clean = typed => typed.toUpperCase().replace(/[^A-Z0-9]/g, '');

    async function openSync(scanned) {
        const view = screen('Sync devices');
        if (!view) return;
        const { body, say, root } = view;
        let drawn = '';
        let showCode = false;

        async function draw(force) {
            const config = await stored();
            if (!root.isConnected) return watchers.delete(watch);
            const now = canonical([config && config.device, devices, showCode]);
            say(config || state !== 'Up to date' ? state : '');
            if (!force && now === drawn) return;
            drawn = now;
            body.textContent = '';
            if (config) linked(config);
            else unlinked();
        }
        const watch = () => draw(false);

        function linked(config) {
            KIT.element('p', { textContent: 'This device is linked. Changes are shared automatically while the app is open.' }, body);
            KIT.element('p', { textContent: 'Active sync devices:' }, body).style.fontWeight = '700';
            for (const [id, device] of Object.entries(devices || {})) {
                const mine = id === config.device;
                const row = KIT.element('div', {}, body);
                row.className = 'device';
                row.style.cssText = 'display:flex;align-items:center;gap:8px;margin:6px 0;padding:10px;border:1px solid #94a3b8;border-radius:10px';
                const when = new Date(device.seen).toLocaleString([], { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
                const label = KIT.element('div', { textContent: device.name + (mine ? ' (this device)' : ' · last seen ' + when) }, row);
                label.style.flex = '1';
                action(view, row, mine ? 'Stop' : 'Remove', async () => {
                    if (!confirm(mine ? 'Stop syncing this device? Its data stays.' : 'Remove this device from sync? Its data stays on it.')) return say('');
                    await remove(id);
                    await draw(true);
                });
            }
            if (!devices) KIT.element('p', { textContent: 'Loading the list…' }, body);
            if (showCode) {
                KIT.element('p', { textContent: 'On the other device, scan this or type the code. Keep it private: anyone with it can read your journal.' }, body);
                body.appendChild(KIT.qr(location.origin + location.pathname + '#sync=' + KIT.shown(config.code)));
                KIT.element('div', { className: 'code', textContent: KIT.shown(config.code) }, body);
                action(view, body, 'Hide code', async () => { showCode = false; await draw(true); });
            } else {
                action(view, body, 'Add a device', async () => { showCode = true; await draw(true); });
            }
            action(view, body, 'Sync now', async () => { await sync(true); await draw(true); });
        }

        function unlinked() {
            KIT.element('p', { textContent: 'Link your devices so that they stay the same, until you remove them.' }, body);
            action(view, body, 'Start sync on this device', async () => { await start(); showCode = true; await draw(true); });
            KIT.element('p', { textContent: 'Or join: type the sync code from a linked device.' }, body);
            const input = KIT.element('input', { placeholder: 'XXXX-XXXX-XXXX-XXXX', maxLength: 24, autocomplete: 'off', spellcheck: false }, body);
            input.setAttribute('aria-label', 'Sync code');
            input.value = scanned;
            const joinButton = action(view, body, 'Join', async () => {
                const code = clean(input.value);
                if (code.length !== 16) throw new Error('The code has 16 letters and numbers.');
                const group = await fetchGroup(code, 0);
                if (!group) throw new Error('No sync group with this code.');
                const finish = async how => { await join(code, how); await draw(true); };
                if (count(local()) === 0) return finish('replace');
                body.textContent = '';
                say('');
                choose(view, body, local(), group.value.data, finish);
            });
            // A scanned code goes straight on to Merge or Replace.
            if (scanned) { scanned = ''; joinButton.click(); }
        }

        watchers.add(watch);
        await draw(true);
        sync(true);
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
            view.say('Done.');
        });
    }

    let pending = '';
    const LINK = /^#sync=([A-Za-z0-9-]+)$/;
    pending = (location.hash.match(LINK) || [])[1] || '';
    try {
        if (pending) sessionStorage.setItem('fx.sync', pending);
        else pending = sessionStorage.getItem('fx.sync') || '';
    } catch (e) { /* the address alone is used */ }
    if (pending) history.replaceState(null, '', location.pathname + location.search);
    addEventListener('hashchange', () => { if (LINK.test(location.hash)) location.reload(); });

    window.fxSync = {
        open: () => openSync(''),
        received,
        bind(read, apply) {
            if (app) { app = { read, apply }; return; }
            app = { read, apply };
            stored().then(config => { if (config) sync(true); });
            let ticks = 0;
            // Changes made here go out within seconds; the relay is asked every 30 seconds.
            setInterval(() => { if (document.visibilityState === 'visible') sync(++ticks % 6 === 0); }, 5000);
            document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') sync(true); });
            addEventListener('online', () => sync(true));
            if (pending) {
                try { sessionStorage.removeItem('fx.sync'); } catch (e) {}
                openSync(pending);
                pending = '';
            }
        },
    };
})();
