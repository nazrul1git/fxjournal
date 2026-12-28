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
await page.screenshot({ path: 'app.png' });
const privacy = await context.newPage();
privacy.on('console', m => { if (/Content Security Policy/i.test(m.text())) problems.push('privacy: ' + m.text()); });
await privacy.goto('http://localhost:8080/privacy.html');
await privacy.goto('http://localhost:8080/how-to-use.html');
if (!(await privacy.textContent('body')).includes('How to use FX Journal')) problems.push('privacy page did not render');
await browser.close();

if (problems.length) {
    console.log('PROBLEMS:\n' + [...new Set(problems)].join('\n'));
    process.exit(1);
}
console.log('Smoke test passed: app drew, no policy violations.');
