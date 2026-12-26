@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nazrul.fxjournal.data

import com.nazrul.fxjournal.domain.backup.DriveRemote
import com.nazrul.fxjournal.domain.backup.RemoteBackup
import com.nazrul.fxjournal.domain.backup.SignInNeeded
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val FILES = "https://www.googleapis.com/drive/v3/files"
private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart"
private const val FOLDER_NAME = "FX Journal Backup"
private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
private const val BOUNDARY = "fxjournal-backup-boundary"

fun loadGoogleScript(): Unit = js(
    """{
    if (document.getElementById('gis') || !navigator.onLine) return;
    const script = document.createElement('script');
    script.id = 'gis';
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.onerror = () => script.remove();
    document.head.appendChild(script);
}""",
)

private fun requestToken(clientId: String, onToken: (String, Int) -> Unit, onError: (String) -> Unit): Unit = js(
    """{
    if (!(globalThis.google && google.accounts && google.accounts.oauth2)) {
        onError('Google sign-in has not loaded yet. Check the internet connection and try again.');
        return;
    }
    const client = google.accounts.oauth2.initTokenClient({
        client_id: clientId,
        scope: 'https://www.googleapis.com/auth/drive.file',
        callback: r => { if (r.access_token) onToken(r.access_token, Number(r.expires_in)); else onError('Google did not give access.'); },
        error_callback: e => onError(e.type === 'popup_failed_to_open' ? 'The browser blocked the Google window. Tap again.' : 'Google sign-in was not completed.'),
    });
    client.requestAccessToken();
}""",
)

private fun revoke(token: String): Unit =
    js("{ if (globalThis.google && google.accounts && google.accounts.oauth2) google.accounts.oauth2.revoke(token); }")

/** Drive REST API with the drive.file scope: the app only sees files it created. */
class GoogleDrive : DriveRemote {
    private val client = HttpClient(Js)

    // Memory only: never written to storage.
    private var token: String? = null
    private var expiresAt = 0L
    private var folder: String? = null

    override val hasToken: Boolean
        get() = token != null && Clock.System.now().toEpochMilliseconds() < expiresAt

    override suspend fun signIn(clientId: String) {
        check(clientId.isNotBlank()) { "Add your Google client ID first (see the setup guide)." }
        loadGoogleScript()
        suspendCoroutine<Unit> { continuation ->
            requestToken(
                clientId,
                { value, seconds ->
                    token = value
                    // Stop a minute early so a request does not expire on the way.
                    expiresAt = Clock.System.now().toEpochMilliseconds() + (seconds - 60) * 1000L
                    folder = null
                    continuation.resume(Unit)
                },
                { continuation.resumeWithException(IllegalStateException(it)) },
            )
        }
    }

    override fun signOut() {
        token?.let(::revoke)
        token = null
        folder = null
    }

    private suspend fun call(method: HttpMethod, url: String, block: HttpRequestBuilder.() -> Unit = {}): String {
        val current = token?.takeIf { hasToken } ?: throw SignInNeeded()
        val response = client.request(url) {
            this.method = method
            header("Authorization", "Bearer $current")
            block()
        }
        val code = response.status.value
        if (code == 401) {
            token = null
            throw SignInNeeded()
        }
        check(code in 200..299) { "Google Drive answered with error $code." }
        return response.bodyAsText()
    }

    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun JsonObject.text(name: String): String = get(name)?.jsonPrimitive?.content.orEmpty()

    private suspend fun search(query: String, fields: String): List<JsonObject> {
        val found = mutableListOf<JsonObject>()
        var page: String? = null
        do {
            val result = parse(
                call(HttpMethod.Get, FILES) {
                    parameter("q", query)
                    parameter("fields", "nextPageToken,files($fields)")
                    parameter("pageSize", 100)
                    page?.let { parameter("pageToken", it) }
                },
            )
            found += result["files"]?.jsonArray.orEmpty().map { it.jsonObject }
            page = result["nextPageToken"]?.jsonPrimitive?.content
        } while (page != null)
        return found
    }

    private suspend fun folderId(): String = folder ?: run {
        val existing = search("name = '$FOLDER_NAME' and mimeType = '$FOLDER_TYPE' and trashed = false", "id,createdTime")
            .minByOrNull { Instant.parse(it.text("createdTime")) }
        val id = existing?.text("id") ?: parse(
            call(HttpMethod.Post, FILES) {
                val body = buildJsonObject {
                    put("name", FOLDER_NAME)
                    put("mimeType", FOLDER_TYPE)
                }
                setBody(TextContent(body.toString(), ContentType.Application.Json))
            },
        ).text("id")
        folder = id
        id
    }

    override suspend fun list(): List<RemoteBackup> =
        search("'${folderId()}' in parents and trashed = false", "id,appProperties").mapNotNull { file ->
            val properties = file["appProperties"]?.jsonObject ?: return@mapNotNull null
            RemoteBackup(
                id = file.text("id"),
                createdAt = properties.text("createdAt").toLongOrNull() ?: return@mapNotNull null,
                deviceId = properties.text("deviceId"),
                deviceName = properties.text("deviceName"),
                records = properties.text("records").toIntOrNull() ?: 0,
                checksum = properties.text("checksum"),
            )
        }

    override suspend fun upload(info: RemoteBackup, content: String) {
        val parent = folderId()
        val metadata = buildJsonObject {
            put("name", "fxjournal-${Instant.fromEpochMilliseconds(info.createdAt).toString().replace(':', '-')}.json")
            putJsonArray("parents") { add(kotlinx.serialization.json.JsonPrimitive(parent)) }
            putJsonObject("appProperties") {
                put("createdAt", info.createdAt.toString())
                put("deviceId", info.deviceId)
                put("deviceName", info.deviceName)
                put("records", info.records.toString())
                put("checksum", info.checksum)
            }
        }
        val body = "--$BOUNDARY\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$BOUNDARY\r\nContent-Type: application/json\r\n\r\n$content\r\n--$BOUNDARY--"
        val id = parse(
            call(HttpMethod.Post, UPLOAD) {
                setBody(TextContent(body, ContentType.parse("multipart/related; boundary=$BOUNDARY")))
            },
        ).text("id")
        check(id.isNotEmpty()) { "Google Drive did not confirm the upload." }
    }

    override suspend fun download(id: String): String = call(HttpMethod.Get, "$FILES/$id") { parameter("alt", "media") }

    override suspend fun delete(id: String) {
        call(HttpMethod.Delete, "$FILES/$id")
    }
}
