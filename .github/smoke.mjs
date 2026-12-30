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
// Direct transfer between two pages: the text must arrive unchanged.
const sample = JSON.stringify({ note: 'বাংলা '.repeat(20000) });
const sender = await context.newPage();
const receiver = await context.newPage();
await sender.goto('http://localhost:8080/');
await receiver.goto('http://localhost:8080/');
try {
    await sender.evaluate(text => window.fxTransfer(text, () => {}), sample);
    await receiver.evaluate(() => window.fxTransfer('', text => { window.received = text; }));
    await sender.click('#fx-transfer >> text=Send from this browser');
    const offer = await sender.locator('#fx-transfer textarea[readonly]').inputValue({ timeout: 20000 });
    await receiver.click('#fx-transfer >> text=Receive on this browser');
    await receiver.fill('#fx-transfer textarea', offer);
    await receiver.click('#fx-transfer >> text=Make reply code');
    const answer = await receiver.locator('#fx-transfer textarea[readonly]').inputValue({ timeout: 20000 });
    await sender.fill('#fx-transfer textarea:not([readonly])', answer);
    await sender.click('#fx-transfer >> text=Connect');
    await receiver.waitForFunction(() => window.received, null, { timeout: 30000 });
    if (await receiver.evaluate(() => window.received) !== sample) problems.push('Direct transfer changed the data.');
    console.log('Direct transfer code length: ' + offer.length);
} catch (e) {
    problems.push('Direct transfer failed: ' + e.message);
}
await browser.close();

if (problems.length) {
    console.log('PROBLEMS:\n' + [...new Set(problems)].join('\n'));
    process.exit(1);
}
console.log('Smoke test passed: app drew, no policy violations.');
