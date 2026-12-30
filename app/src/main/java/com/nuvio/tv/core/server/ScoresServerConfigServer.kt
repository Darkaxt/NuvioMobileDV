package com.nuvio.tv.core.server

import android.content.Context
import android.content.res.Configuration
import android.text.TextUtils
import com.nuvio.tv.R
import fi.iki.elonen.NanoHTTPD
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.Locale

/**
 * The page to enter address and key of the scores server on the phone, like the one for the custom poster source.
 * It tells whether a key is stored, never the key.
 */
internal class ScoresServerConfigServer(
    private val context: Context,
    /** The stored address, and whether there is a key. */
    private val current: () -> Pair<String, Boolean>,
    /** False for an address that cannot be used. */
    private val onSave: (address: String, key: String) -> Boolean,
    port: Int
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response = when {
        session.method == Method.GET && session.uri == "/" ->
            newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", ScoresServerWebPage.html(context))
        session.method == Method.GET && session.uri == "/api/server" -> current().let { (address, hasKey) ->
            json(Response.Status.OK) {
                put("address", address)
                put("hasKey", hasKey)
            }
        }
        // The content type keeps pages of other origins out: a browser asks this server first, which does not agree.
        session.method == Method.POST && session.uri == "/api/server" &&
            session.headers["content-type"]?.startsWith("application/json") == true -> save(session)
        // What a refused request still sends must not be read as the next one.
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found").apply { closeConnection(true) }
    }

    private fun save(session: IHTTPSession): Response {
        val form = runCatching { Json.parseToJsonElement(session.body()).jsonObject }.getOrNull()
        val address = form?.text("address")
        val isSaved = address != null && onSave(address, form?.text("key").orEmpty())
        return json(if (isSaved) Response.Status.OK else Response.Status.BAD_REQUEST) { put("saved", isSaved) }
    }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun IHTTPSession.body(): String {
        val length = headers["content-length"]?.toIntOrNull()?.takeIf { it in 1..MAX_BODY } ?: return ""
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = inputStream.read(buffer, read, length - read)
            if (count <= 0) break
            read += count
        }
        return buffer.decodeToString(0, read)
    }

    private fun json(status: Response.Status, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", buildJsonObject(fill).toString())
            .apply { addHeader("Cache-Control", "no-store") }

    companion object {
        private const val START_PORT = 8093
        private const val MAX_ATTEMPTS = 10
        private const val MAX_BODY = 8_192

        fun startOnAvailablePort(
            context: Context,
            current: () -> Pair<String, Boolean>,
            onSave: (address: String, key: String) -> Boolean
        ): ScoresServerConfigServer? = (START_PORT until START_PORT + MAX_ATTEMPTS).firstNotNullOfOrNull { port ->
            runCatching {
                ScoresServerConfigServer(context, current, onSave, port).apply { start(SOCKET_READ_TIMEOUT, false) }
            }.getOrNull()
        }
    }
}

private object ScoresServerWebPage {
    fun html(rawContext: Context): String {
        val context = rawContext.inAppLanguage()
        fun text(id: Int): String = TextUtils.htmlEncode(context.getString(id))
        // A JSON string is a JavaScript one too.
        fun script(id: Int): String = JsonPrimitive(context.getString(id)).toString().replace("<", "\\u003c")
        return """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>${text(R.string.app_name)} - ${text(R.string.scores_server_title)}</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#000;color:#fff;
display:flex;justify-content:center;align-items:center;min-height:100vh;padding:16px}
.card{max-width:560px;width:100%;padding:32px 0}
h1{font-size:20px;font-weight:600;margin-bottom:4px}
p{font-size:14px;color:#bbb;margin-bottom:24px;line-height:1.5}
label{display:block;font-size:14px;color:#ddd;margin:16px 0 6px}
input{width:100%;padding:12px 16px;border-radius:12px;border:1px solid #666;background:#000;color:#fff;font-size:16px}
.actions{display:flex;gap:10px;margin-top:20px}
input:disabled,button:disabled{opacity:.4}
button{flex:1;padding:14px;border:1px solid #888;border-radius:100px;background:#000;color:#fff;font-size:15px}
#status{margin-top:16px;font-size:15px;text-align:center;min-height:20px}
</style>
</head>
<body>
<div class="card">
  <h1>${text(R.string.scores_server_title)}</h1>
  <p>${text(R.string.scores_server_description)}</p>
  <label for="address">${text(R.string.scores_server_address)}</label>
  <input id="address" type="url" autocapitalize="off" autocomplete="off" spellcheck="false" placeholder="https://" oninput="changed()">
  <label for="key">${text(R.string.scores_server_key)}</label>
  <input id="key" type="password" autocomplete="off" disabled>
  <div class="actions">
    <button id="save" onclick="save()" disabled>${text(R.string.action_save)}</button>
    <button onclick="remove_()">${text(R.string.action_clear)}</button>
  </div>
  <div id="status" role="status"></div>
</div>
<script>
const by=id=>document.getElementById(id),say=t=>{by('status').textContent=t};
let last='',saved='',hasKey=false;
// As MdbListServer.normalizeAddress: another spelling of the same address keeps the typed key, another address does not.
function norm(a){a=a.trim();if(!a.includes('://'))a='https://'+a;
if(!/^https:\/\/[^\s\/?#@\\:]+(:[0-9]{1,5})?(\/[^\s?#@\\]*)?$/i.test(a))return '';
try{const u=new URL(a);return 'https://'+u.host+u.pathname.replace(/\/+$/,'')}catch(e){return ''}}
function changed(){const now=norm(by('address').value);if(now!==last)by('key').value='';last=now;
by('key').disabled=by('save').disabled=!now;by('key').placeholder=hasKey&&now&&now===saved?${script(R.string.scores_server_key_kept)}:''}
async function load(){try{const d=await(await fetch('/api/server')).json();by('address').value=d.address;by('key').value='';
hasKey=d.hasKey;saved=norm(d.address);changed();if(d.address&&!hasKey)say(${script(R.string.scores_server_key_missing)})}catch(e){}}
async function send(address,key,done){try{const r=await fetch('/api/server',{method:'POST',
headers:{'Content-Type':'application/json'},body:JSON.stringify({address,key})});
say(r.ok?done:${script(R.string.scores_server_address_invalid)});if(r.ok)setTimeout(load,500)}
catch(e){say(${script(R.string.scores_server_phone_failed)})}}
function save(){const a=by('address').value.trim();
if(a)send(a,by('key').value,${script(R.string.scores_server_phone_saved)});else say(${script(R.string.scores_server_address_invalid)})}
function remove_(){send('','',${script(R.string.scores_server_phone_cleared)})}
load();
</script>
</body>
</html>
""".trimIndent()
    }

    private fun Context.inAppLanguage(): Context {
        val tag = getSharedPreferences("app_locale", Context.MODE_PRIVATE).getString("locale_tag", null)
        if (tag.isNullOrEmpty()) return this
        val config = Configuration(resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return createConfigurationContext(config)
    }
}
