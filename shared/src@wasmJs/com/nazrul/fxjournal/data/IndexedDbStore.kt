@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nazrul.fxjournal.data

import com.nazrul.fxjournal.domain.data.LocalStore
import com.nazrul.fxjournal.domain.data.WriteOp
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put

// Version 1 creates every store the later phases need.
private fun openDatabase(onDone: () -> Unit, onError: (String) -> Unit): Unit = js(
    """{
    if (globalThis.fxDb) {
        // A browser may close an idle connection without saying so; try it before trusting it.
        try { globalThis.fxDb.transaction('settings', 'readonly'); onDone(); return; }
        catch (e) { globalThis.fxDb = null; }
    }
    const request = indexedDB.open('fxjournal', 1);
    request.onupgradeneeded = () => {
        const db = request.result;
        for (const name of ['accounts', 'trades', 'limitOrders', 'cashFlows', 'analyses', 'dailyPlans', 'settings']) {
            db.createObjectStore(name, { keyPath: 'id' });
        }
        db.createObjectStore('snapshots', { keyPath: 'createdAt' });
    };
    request.onsuccess = () => {
        globalThis.fxDb = request.result;
        request.result.onclose = () => { globalThis.fxDb = null; };
        request.result.onversionchange = () => { request.result.close(); globalThis.fxDb = null; };
        if (navigator.storage && navigator.storage.persist) navigator.storage.persist();
        onDone();
    };
    request.onerror = () => onError(String(request.error));
}""",
)

private fun readStore(name: String, onDone: (String) -> Unit, onError: (String) -> Unit): Unit = js(
    """{
    try {
        const request = globalThis.fxDb.transaction(name, 'readonly').objectStore(name).getAll();
        request.onsuccess = () => onDone(JSON.stringify(request.result));
        request.onerror = () => onError(String(request.error));
    } catch (e) { onError(String(e)); }
}""",
)

private fun writeBatch(batch: String, onDone: () -> Unit, onError: (String) -> Unit): Unit = js(
    """{
    try {
        const ops = JSON.parse(batch);
        const names = [...new Set(ops.map(op => op.store))];
        const tx = globalThis.fxDb.transaction(names, 'readwrite');
        tx.oncomplete = () => onDone();
        tx.onabort = () => onError(String(tx.error));
        try {
            for (const op of ops) {
                const store = tx.objectStore(op.store);
                if (op.json === undefined) store.delete(op.store === 'snapshots' ? Number(op.id) : op.id);
                else store.put(JSON.parse(op.json));
            }
        } catch (e) { tx.abort(); }
    } catch (e) { onError(String(e)); }
}""",
)

class IndexedDbStore : LocalStore {
    private suspend fun open() = suspendCoroutine<Unit> { continuation ->
        openDatabase(
            { continuation.resume(Unit) },
            { continuation.resumeWithException(IllegalStateException(it)) },
        )
    }

    override suspend fun readAll(store: String): String {
        open()
        return suspendCoroutine { continuation ->
            readStore(
                store,
                { continuation.resume(it) },
                { continuation.resumeWithException(IllegalStateException(it)) },
            )
        }
    }

    override suspend fun write(ops: List<WriteOp>) {
        open()
        val batch = buildJsonArray {
            for (op in ops) {
                addJsonObject {
                    put("store", op.store)
                    put("id", op.id)
                    val json = op.json
                    if (json != null) put("json", json)
                }
            }
        }
        suspendCoroutine<Unit> { continuation ->
            writeBatch(
                Json.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), batch),
                { continuation.resume(Unit) },
                { continuation.resumeWithException(IllegalStateException(it)) },
            )
        }
    }
}
