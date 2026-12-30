// Passes encrypted data from one device to another. It never sees the code or the key.
// An upload is removed when it has been received, or after 15 minutes.
import { DurableObject } from 'cloudflare:workers';

const KEEP_MS = 15 * 60 * 1000;
const MAX_BYTES = 1900000; // one stored value may hold 2 MB
const IDLE_MS = 180 * 24 * 60 * 60 * 1000; // a sync group nobody uses is removed

/** The app's own addresses: GitHub Pages, its copy on this Cloudflare account, and the release test. */
function allowed(origin, host) {
    const account = host.slice(host.indexOf('.'));
    return origin === 'https://nazrul404.github.io' || origin === 'https://fxjournal' + account || origin === 'http://localhost:8080';
}

export default {
    async fetch(request, env) {
        const url = new URL(request.url);
        const origin = request.headers.get('Origin') || '';
        if (!allowed(origin, url.host)) return new Response('Not allowed', { status: 403 });
        const cors = {
            'Access-Control-Allow-Origin': origin,
            'Access-Control-Allow-Methods': 'GET, PUT, DELETE',
            'Access-Control-Allow-Headers': 'If-Version',
            'Access-Control-Expose-Headers': 'X-Version',
            'Access-Control-Max-Age': '600',
            'Cache-Control': 'no-store',
            'Vary': 'Origin',
        };
        if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
        const match = url.pathname.match(/^\/([ts])\/([0-9a-f]{64})$/);
        if (!match) return new Response('Not found', { status: 404, headers: cors });
        if (Number(request.headers.get('Content-Length') || 0) > MAX_BYTES) {
            return new Response('Too large', { status: 413, headers: cors });
        }
        const answer = await env.DROP.get(env.DROP.idFromName(match[1] === 's' ? 's' + match[2] : match[2])).fetch(request);
        const headers = new Headers(answer.headers);
        for (const [name, value] of Object.entries(cors)) headers.set(name, value);
        return new Response(answer.body, { status: answer.status, headers });
    },
};

export class Drop extends DurableObject {
    async fetch(request) {
        const storage = this.ctx.storage;
        if (new URL(request.url).pathname.startsWith('/s/')) return this.group(request);
        if (request.method === 'PUT') {
            const data = await request.arrayBuffer();
            if (data.byteLength === 0 || data.byteLength > MAX_BYTES) return new Response('Too large', { status: 413 });
            if (await storage.get('data')) return new Response('Already used', { status: 409 });
            await storage.put('data', data);
            await storage.setAlarm(Date.now() + KEEP_MS);
            return new Response(null, { status: 201 });
        }
        if (request.method === 'GET') {
            const data = await storage.get('data');
            return data ? new Response(data) : new Response('Nothing here', { status: 404 });
        }
        if (request.method === 'DELETE') {
            await storage.deleteAlarm();
            await storage.deleteAll();
            return new Response(null, { status: 204 });
        }
        return new Response('Not allowed', { status: 405 });
    }

    /** The block of one sync group. A write names the version it is based on. */
    async group(request) {
        const storage = this.ctx.storage;
        const version = (await storage.get('version')) || 0;
        const headers = next => ({ 'X-Version': String(next) });
        if (request.method === 'GET') {
            const data = await storage.get('data');
            if (!data) return new Response('Nothing here', { status: 404 });
            if (((await storage.getAlarm()) || 0) < Date.now() + IDLE_MS - 24 * 60 * 60 * 1000) await storage.setAlarm(Date.now() + IDLE_MS);
            if (Number(new URL(request.url).searchParams.get('v')) === version) return new Response(null, { status: 304 });
            return new Response(data, { headers: headers(version) });
        }
        if (request.method === 'PUT') {
            const data = await request.arrayBuffer();
            if (data.byteLength === 0 || data.byteLength > MAX_BYTES) return new Response('Too large', { status: 413 });
            if (Number(request.headers.get('If-Version')) !== version) return new Response('Changed', { status: 412 });
            await storage.put({ data, version: version + 1 });
            await storage.setAlarm(Date.now() + IDLE_MS);
            return new Response(null, { status: 201, headers: headers(version + 1) });
        }
        if (request.method === 'DELETE') {
            await storage.deleteAlarm();
            await storage.deleteAll();
            return new Response(null, { status: 204 });
        }
        return new Response('Not allowed', { status: 405 });
    }

    async alarm() {
        await this.ctx.storage.deleteAll();
    }
}
