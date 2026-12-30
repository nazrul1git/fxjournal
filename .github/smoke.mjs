// Opens the built site in a real browser. Fails if the app does not draw or a security policy blocks anything.
import { chromium } from 'playwright';

const problems = [];
const browser = await chromium.launch();
const context = await browser.newContext({ serviceWorkers: 'allow' });
const page = await context.newPage();
await page.addInitScript(() => {
    document.addEventListener('securitypolicyviolation', e =>
        console.log('CSPVIOLATION ' + e.violatedDirective + ' ' + e.blockedURI));
});
page.on('console', m => {
    if (m.text().startsWith('CSPVIOLATION') || /Content Security Policy/i.test(m.text())) problems.push(m.text());
});
page.on('pageerror', e => problems.push('pageerror ' + e.message));

await page.goto('http://localhost:8080/');
try {
    await page.waitForSelector('canvas', { timeout: 90000 });
    await page.waitForTimeout(8000);
} catch {
    problems.push('The app did not draw a canvas.');
}
if (await page.locator('#splash').count()) problems.push('The loading animation stayed on screen.');

// Hold back the app file, so the loading animation can be seen.
const slow = await browser.newContext({ serviceWorkers: 'block', viewport: { width: 390, height: 844 } });
const waiting = await slow.newPage();
await waiting.route('**/*.wasm', () => {});
await waiting.goto('http://localhost:8080/', { waitUntil: 'commit' });
try {
    await waiting.waitForSelector('#splash .bars', { timeout: 20000 });
    await waiting.waitForTimeout(500);
    await waiting.screenshot({ path: 'splash.png' });
} catch {
    problems.push('The loading animation did not show.');
}
await slow.close();

// Phone screenshots of every section, for checking the design.
await page.setViewportSize({ width: 390, height: 844 });
for (const [index, name] of ['dashboard', 'journal', 'analysis', 'calendar', 'settings'].entries()) {
    await page.mouse.click(39 + 78 * index, 810);
    await page.waitForTimeout(1500);
    await page.screenshot({ path: name + '.png' });
}
await page.emulateMedia({ colorScheme: 'dark' });
await page.mouse.click(39, 810);
await page.waitForTimeout(1500);
await page.screenshot({ path: 'dashboard-dark.png' });

// Take the drawing surface away, as an idle phone does: the page must reload and draw again.
await page.evaluate(() => {
    window.beforeLoss = true;
    const find = root => root.querySelector('canvas')
        || [...root.querySelectorAll('*')].map(e => e.shadowRoot && find(e.shadowRoot)).find(Boolean);
    const canvas = find(document);
    const gl = canvas.getContext('webgl2') || canvas.getContext('webgl');
    gl.getExtension('WEBGL_lose_context').loseContext();
});
try {
    await page.waitForFunction(() => !window.beforeLoss, null, { timeout: 20000 });
    await page.waitForSelector('canvas', { timeout: 60000 });
} catch {
    problems.push('The app did not recover from a lost drawing surface.');
}
const privacy = await context.newPage();
privacy.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('privacy: ' + m.text()); });
await privacy.goto('http://localhost:8080/privacy.html');
await privacy.goto('http://localhost:8080/how-to-use.html');
if (!(await privacy.textContent('body')).includes('How to use FX Journal')) problems.push('privacy page did not render');
// Transfer with a code, through the real service: the text must arrive unchanged.
const sample = JSON.stringify({ note: 'বাংলা '.repeat(20000) });
const sender = await context.newPage();
const receiver = await context.newPage();
for (const p of [sender, receiver]) {
    p.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('transfer: ' + m.text()); });
    p.on('console', m => { if (m.type() === 'error') console.log('CONSOLE ' + m.text()); });
    p.on('requestfailed', r => console.log('REQFAILED ' + r.method() + ' ' + r.url().slice(0, 40) + ' ' + r.failure()?.errorText));
    p.on('response', r => { if (r.url().includes('ntfy')) console.log('NTFY ' + r.request().method() + ' ' + r.status() + ' ' + JSON.stringify(r.headers())); });
    await p.goto('http://localhost:8080/');
}
await sender.evaluate(text => window.fxTransfer(text, () => {}), sample);
await receiver.evaluate(() => window.fxTransfer('', text => { window.received = text; }));
await sender.click('#fx-transfer >> text=Send: get a code');
await sender.waitForFunction(() => document.querySelector('#fx-transfer .code') || !/…$/.test(document.querySelector('#fx-transfer .status').textContent), null, { timeout: 60000 });
let failure = null;
if (await sender.locator('#fx-transfer .code').count()) {
    await receiver.fill('#fx-transfer input', await sender.textContent('#fx-transfer .code'));
    await receiver.click('#fx-transfer button:text-is("Receive")');
    try {
        await receiver.waitForFunction(() => window.received, null, { timeout: 60000 });
        if (await receiver.evaluate(() => window.received) !== sample) failure = 'the data changed';
    } catch {
        failure = await receiver.textContent('#fx-transfer .status');
    }
} else {
    failure = await sender.textContent('#fx-transfer .status');
}
// A busy service (shared CI addresses) must not stop a release; anything else must.
if (failure && !failure.includes('busy')) problems.push('Code transfer failed: ' + failure);
console.log('CODE TRANSFER: ' + (failure || 'OK'));
await browser.close();

if (problems.length) {
    console.log('PROBLEMS:\n' + [...new Set(problems)].join('\n'));
    process.exit(1);
}
console.log('Smoke test passed: app drew, no policy violations.');
