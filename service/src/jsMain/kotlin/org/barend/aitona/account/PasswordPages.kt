package org.barend.aitona.account

import org.barend.aitona.authentication.base64Url
import org.barend.aitona.authentication.randomBytes
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES
import org.barend.aitona.foundation.ERROR_CODE_TOO_MANY_REQUESTS
import org.barend.aitona.foundation.escapeHtml
import org.barend.aitona.foundation.headersOf
import web.http.BodyInit
import web.http.Response
import web.http.ResponseInit

// The two pages of the links in the emails: accepting an invite (/invite), and a new password
// (/password). One form; only the texts and the endpoints differ. The texts come from R2 (Texts.kt),
// in the language of the link (?lang=), else of the browser, else English. The token is in the
// fragment (#token=…): the browser never sends it, so it reaches no log. A GET changes nothing,
// so the link scanners of mail programs don't use the token up.

/** The page's JavaScript gets these as JSON, never pasted into the code. */
private fun jsonString(text: String): String = buildString {
    append('"')
    for (c in text) {
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '<' -> append("\\u003c")    // no </script> inside the script
            c == '>' -> append("\\u003e")
            c == '&' -> append("\\u0026")
            c.code < 0x20 || c == ' ' || c == ' ' -> append("\\u" + c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}

/**
 * The texts of the page for its script: the common page.* ones, and those of this page
 * (page.invite.* or page.password.*) without their prefix. {site} and {min} are filled in; the
 * script fills {email}, {name} and {inviter}.
 */
fun pageTexts(texts: Texts, isInvite: Boolean, siteName: String): Map<String, String> {
    val own = if (isInvite) "page.invite." else "page.password."
    val values = arrayOf<Pair<String, Any?>>("site" to siteName, "min" to PASSWORD_MIN_LENGTH)
    val common = texts.all("page.", *values).mapKeys { it.key.removePrefix("page.") }.filterKeys { '.' !in it }
    return common + texts.all(own, *values).mapKeys { it.key.removePrefix(own) }
}

fun passwordPageHtml(isInvite: Boolean, siteName: String, studioUrl: String?, texts: Texts, nonce: String = ""): String {
    val t = pageTexts(texts, isInvite, siteName)
    fun text(key: String) = escapeHtml(t[key] ?: key)
    val textsJson = t.entries.joinToString(",", "{", "}") { (key, value) -> "${jsonString(key)}:${jsonString(value)}" }
    val config = """{"t":$textsJson,"endpoint":${jsonString("/" + if (isInvite) PAGE_INVITE else PAGE_PASSWORD)},"invite":$isInvite,""" +
        """"min":$PASSWORD_MIN_LENGTH,"app":${studioUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { jsonString(it) } ?: "null"},""" +
        // The router's paths and the service's codes, so the script never repeats them
        """"info":${jsonString("/$PATH_INFO")},"save":${jsonString("/" + if (isInvite) PATH_ACCEPT else PATH_SET)},""" +
        """"codes":{"link":$ERROR_CODE_PASSWORD_LINK,"rules":$ERROR_CODE_PASSWORD_RULES,"tooMany":$ERROR_CODE_TOO_MANY_REQUESTS}}"""
    return """<!DOCTYPE html>
<html lang="${escapeHtml(texts.language)}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>${text("title")} – ${escapeHtml(siteName)}</title>
<style>
body { font-family: system-ui, sans-serif; line-height: 1.5; margin: 0; background: #f4f1ea; color: #222; }
main { max-width: 26em; margin: 3em auto; padding: 2em; background: #fff; border-radius: 8px; box-shadow: 0 1px 4px rgba(0,0,0,.1); }
h1 { font-size: 1.4em; margin-top: 0; }
label { display: block; margin-top: 1em; font-weight: 600; }
input { width: 100%; box-sizing: border-box; padding: .5em; font-size: 1em; border: 1px solid #999; border-radius: 4px; }
button { margin-top: 1.5em; padding: .6em 1.2em; font-size: 1em; background: #2f5d50; color: #fff; border: 0; border-radius: 4px; cursor: pointer; }
button:disabled { opacity: .6; cursor: default; }
.rules { color: #555; font-size: .9em; }
.error { color: #a02020; }
[hidden] { display: none; }
</style>
</head>
<body>
<main>
<h1>${text("title")}</h1>
<p id="message">${text("wait")}</p>
<form id="form" hidden>
  <p class="rules">${text("rules")}</p>
  <input type="email" id="username" autocomplete="username" hidden>
  <label for="password">${text("password")}</label>
  <input type="password" id="password" autocomplete="new-password" required minlength="$PASSWORD_MIN_LENGTH" maxlength="$PASSWORD_MAX_LENGTH">
  <label for="repeat">${text("repeat")}</label>
  <input type="password" id="repeat" autocomplete="new-password" required>
  <p id="error" class="error" role="alert"></p>
  <button id="save" type="submit">${text("save")}</button>
</form>
<p id="app" hidden><a id="app-link" href="#">${text("to_app")}</a></p>
</main>
<script nonce="$nonce">
const config = $config;
const t = config.t;
const problems = { TOO_SHORT: t.too_short, TOO_LONG: t.too_long, TOO_COMMON: t.too_common, PERSONAL: t.too_common };
const token = new URLSearchParams(location.hash.slice(1)).get("token") || "";
// The token out of the address bar and the history
history.replaceState(null, "", location.pathname);
const message = document.getElementById("message");
const form = document.getElementById("form");
const error = document.getElementById("error");
let info = null;

function fill(text) {
  // Functions as replacements: a name with "$&" in it stays as it is
  return text.replace("{email}", () => info ? info.email : "").replace("{name}", () => info ? info.name : "")
    .replace("{inviter}", () => info && info.invitedBy ? info.invitedBy : t.whoever_invited);
}

async function post(path, body) {
  const response = await fetch(config.endpoint + path, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
  const json = await response.json().catch(() => ({}));
  return { ok: response.ok, json: json };
}

function failure(json) {
  if (json.code === config.codes.link) { form.hidden = true; message.textContent = fill(t.dead); return; }
  if (json.code === config.codes.rules) { error.textContent = problems[json.detail] || problems.TOO_COMMON; return; }
  if (json.code === config.codes.tooMany) { error.textContent = t.too_many; return; }
  error.textContent = t.wrong;
}

async function start() {
  if (!token) { message.textContent = fill(t.dead); return; }
  try {
    const answer = await post(config.info, { token: token });
    if (!answer.ok) {
      message.textContent = answer.json.code === config.codes.tooMany ? t.too_many
        : answer.json.code === config.codes.link ? fill(t.dead) : t.wrong;
      return;
    }
    info = answer.json;
    message.textContent = (config.invite ? fill(t.dear) + " " + (info.invitedBy ? fill(t.invited_you) + " " : "") : "") + fill(t.intro);
    document.getElementById("username").value = info.email;
    form.hidden = false;
    document.getElementById("password").focus();
  } catch (e) {
    message.textContent = t.unreachable;
  }
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  error.textContent = "";
  const password = document.getElementById("password").value;
  if (password !== document.getElementById("repeat").value) { error.textContent = t.not_equal; return; }
  if (password.length < config.min) { error.textContent = problems.TOO_SHORT; return; }
  const save = document.getElementById("save");
  save.disabled = true;
  try {
    const answer = await post(config.save, { token: token, password: password });
    if (answer.ok) {
      form.hidden = true;
      message.textContent = t.done;
      if (config.app) { document.getElementById("app-link").href = config.app; document.getElementById("app").hidden = false; }
    } else {
      failure(answer.json);
    }
  } catch (e) {
    error.textContent = t.unreachable;
  } finally {
    save.disabled = false;
  }
});

start();
</script>
</body>
</html>
"""
}

private const val PAGE_NONCE_BYTES = 16

/**
 * GET /invite and GET /password, in the language of ?lang=, else the browser's, else English.
 * Strict headers: no framing, no referrer, no caching, only our own script.
 */
suspend fun handlePasswordPage(call: Call, isInvite: Boolean): Response {
    val language = languageCode(call.url.searchParams.get(LANGUAGE_PARAMETER))
        ?: firstAcceptedLanguage(call.request.headers.get("Accept-Language"))
    val texts = loadTexts(call.env, language)
    // Only the page's own script runs: it carries this answer's nonce, which nothing else can know
    val nonce = base64Url.encode(randomBytes(PAGE_NONCE_BYTES))
    val html = passwordPageHtml(isInvite, siteName(call.env), studioUrl(call.env), texts, nonce)
    return Response(BodyInit(html), ResponseInit(status = 200.toShort(), headers = headersOf(
        "Content-Type" to "text/html; charset=utf-8",
        "Content-Language" to texts.language,
        "Content-Security-Policy" to "default-src 'none'; script-src 'nonce-$nonce'; style-src 'unsafe-inline'; " +
            "connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'",
        "Cross-Origin-Opener-Policy" to "same-origin",
        "Referrer-Policy" to "no-referrer",
        "Cache-Control" to "no-store",
        "X-Content-Type-Options" to "nosniff",
    )))
}
