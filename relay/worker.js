// Passes encrypted data from one device to another. It never sees the code or the key.
// An upload is removed when it has been received, or after 15 minutes.
import { DurableObject } from 'cloudflare:workers';

const KEEP_MS = 15 * 60 * 1000;
const MAX_BYTES = 1900000; // one stored value may hold 2 MB

/** The app's own address on GitHub Pages, and the release test. */
function allowed(origin) {
    return origin === 'https://nazrul404.github.io' || origin === 'http://localhost:8080';
}

export default {
    async fetch(request, env) {
        const url = new URL(request.url);
        const origin = request.headers.get('Origin') || '';
        if (!allowed(origin)) return new Response('Not allowed', { status: 403 });
        const cors = {
            'Access-Control-Allow-Origin': origin,
            'Access-Control-Allow-Methods': 'GET, HEAD, PUT, DELETE',
            'Access-Control-Max-Age': '600',
            'Cache-Control': 'no-store',
            'Vary': 'Origin',
        };
        if (request.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
        // Slows down anyone who floods the relay, counted per address.
        const { success } = await env.LIMIT.limit({ key: request.headers.get('CF-Connecting-IP') || 'unknown' });
        if (!success) return new Response('Too many requests', { status: 429, headers: cors });
        const match = url.pathname.match(/^\/t\/([0-9a-f]{64})$/);
        if (!match) return new Response('Not found', { status: 404, headers: cors });
        if (Number(request.headers.get('Content-Length') || 0) > MAX_BYTES) {
            return new Response('Too large', { status: 413, headers: cors });
        }
        const answer = await env.DROP.get(env.DROP.idFromName(match[1])).fetch(request);
        const headers = new Headers(answer.headers);
        for (const [name, value] of Object.entries(cors)) headers.set(name, value);
        return new Response(answer.body, { status: answer.status, headers });
    },
};

export class Drop extends DurableObject {
    async fetch(request) {
        const storage = this.ctx.storage;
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
        if (request.method === 'HEAD') {
            return new Response(null, { status: (await storage.get('data')) ? 200 : 404 });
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
