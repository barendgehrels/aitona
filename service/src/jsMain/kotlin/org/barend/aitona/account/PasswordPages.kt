package org.barend.aitona.account

import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES
import org.barend.aitona.foundation.ERROR_CODE_TOO_MANY_REQUESTS
import org.barend.aitona.foundation.escapeHtml
import org.barend.aitona.foundation.headersOf
import web.http.BodyInit
import web.http.Response
import web.http.ResponseInit

// The two pages of the links in the emails, in Dutch: accepting an invite (/invite), and a new
// password (/password). One form; only the texts and the endpoints differ. The token is in the
// fragment (#token=…): the browser never sends it, so it reaches no log. A GET changes nothing,
// so the link scanners of mail programs don't use the token up.

private class PageTexts(
    val title: String,
    val intro: String,
    val button: String,
    val done: String,
    val dead: String,
    val endpoint: String,
)

private val inviteTexts = PageTexts(
    title = "Welkom",
    intro = "Kies je wachtwoord voor {site}. Daarna log je in met {email} en dit wachtwoord.",
    button = "Wachtwoord opslaan",
    done = "Welkom! Je wachtwoord is opgeslagen. Je kunt nu inloggen in de app.",
    dead = "Deze link werkt niet meer: hij is al gebruikt, of verlopen. Vraag {inviter} om je opnieuw uit te nodigen.",
    endpoint = PAGE_INVITE,
)

private val passwordTexts = PageTexts(
    title = "Nieuw wachtwoord",
    intro = "Kies een nieuw wachtwoord voor {email}.",
    button = "Wachtwoord opslaan",
    done = "Je wachtwoord is gewijzigd. Je kunt nu inloggen in de app; op andere apparaten log je opnieuw in.",
    dead = "Deze link werkt niet meer: hij is al gebruikt, of verlopen. Vraag een nieuwe aan met \"Wachtwoord vergeten\" in de app.",
    endpoint = PAGE_PASSWORD,
)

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

fun passwordPageHtml(isInvite: Boolean, siteName: String, appUrl: String?): String {
    val t = if (isInvite) inviteTexts else passwordTexts
    val config = """{"site":${jsonString(siteName)},"intro":${jsonString(t.intro)},"done":${jsonString(t.done)},""" +
        """"dead":${jsonString(t.dead)},"endpoint":${jsonString("/" + t.endpoint)},"invite":$isInvite,""" +
        """"min":$PASSWORD_MIN_LENGTH,"app":${appUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { jsonString(it) } ?: "null"},""" +
        // The router's paths and the service's codes, so the script never repeats them
        """"info":${jsonString("/$PATH_INFO")},"save":${jsonString("/" + if (isInvite) PATH_ACCEPT else PATH_SET)},""" +
        """"codes":{"link":$ERROR_CODE_PASSWORD_LINK,"rules":$ERROR_CODE_PASSWORD_RULES,"tooMany":$ERROR_CODE_TOO_MANY_REQUESTS}}"""
    return """<!DOCTYPE html>
<html lang="nl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>${escapeHtml(t.title)} – ${escapeHtml(siteName)}</title>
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
<h1>${escapeHtml(t.title)}</h1>
<p id="message">Even geduld…</p>
<form id="form" hidden>
  <p class="rules">Minstens $PASSWORD_MIN_LENGTH tekens. Elk teken mag, ook spaties: een zin als wachtwoord is goed.</p>
  <input type="email" id="username" autocomplete="username" hidden>
  <label for="password">Wachtwoord</label>
  <input type="password" id="password" autocomplete="new-password" required minlength="$PASSWORD_MIN_LENGTH" maxlength="$PASSWORD_MAX_LENGTH">
  <label for="repeat">Nog een keer</label>
  <input type="password" id="repeat" autocomplete="new-password" required>
  <p id="error" class="error" role="alert"></p>
  <button id="save" type="submit">${escapeHtml(t.button)}</button>
</form>
<p id="app" hidden><a id="app-link" href="#">Naar de app</a></p>
</main>
<script>
const config = $config;
const problems = {
  TOO_SHORT: "Het wachtwoord is te kort: minstens " + config.min + " tekens.",
  TOO_LONG: "Het wachtwoord is te lang.",
  TOO_COMMON: "Dit wachtwoord is te eenvoudig. Kies een ander, bijvoorbeeld een korte zin.",
  PERSONAL: "Dit wachtwoord is te eenvoudig. Kies een ander, bijvoorbeeld een korte zin.",
};
const token = new URLSearchParams(location.hash.slice(1)).get("token") || "";
// The token out of the address bar and the history
history.replaceState(null, "", location.pathname);
const message = document.getElementById("message");
const form = document.getElementById("form");
const error = document.getElementById("error");
let info = null;

function fill(text) {
  // Functions as replacements: a name with "$&" in it stays as it is
  return text.replace("{site}", () => config.site).replace("{email}", () => info ? info.email : "")
    .replace("{inviter}", () => info && info.invitedBy ? info.invitedBy : "wie je uitnodigde");
}

async function post(path, body) {
  const response = await fetch(config.endpoint + path, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
  const json = await response.json().catch(() => ({}));
  return { ok: response.ok, json: json };
}

function failure(json) {
  if (json.code === config.codes.link) { form.hidden = true; message.textContent = fill(config.dead); return; }
  if (json.code === config.codes.rules) { error.textContent = problems[json.detail] || problems.TOO_COMMON; return; }
  if (json.code === config.codes.tooMany) { error.textContent = "Te veel pogingen. Probeer het over een minuut opnieuw."; return; }
  error.textContent = "Er ging iets mis. Probeer het later opnieuw.";
}

async function start() {
  if (!token) { message.textContent = fill(config.dead); return; }
  try {
    const answer = await post(config.info, { token: token });
    if (!answer.ok) {
      message.textContent = answer.json.code === config.codes.tooMany ? "Te veel pogingen. Probeer het over een minuut opnieuw."
        : answer.json.code === config.codes.link ? fill(config.dead) : "Er ging iets mis. Probeer het later opnieuw.";
      return;
    }
    info = answer.json;
    message.textContent = (config.invite ? "Beste " + info.name + ". " + (info.invitedBy ? info.invitedBy + " heeft je uitgenodigd. " : "") : "") + fill(config.intro);
    document.getElementById("username").value = info.email;
    form.hidden = false;
    document.getElementById("password").focus();
  } catch (e) {
    message.textContent = "De server is niet bereikbaar. Probeer het later opnieuw.";
  }
}

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  error.textContent = "";
  const password = document.getElementById("password").value;
  if (password !== document.getElementById("repeat").value) { error.textContent = "De twee wachtwoorden zijn niet gelijk."; return; }
  if (password.length < config.min) { error.textContent = problems.TOO_SHORT; return; }
  const save = document.getElementById("save");
  save.disabled = true;
  try {
    const answer = await post(config.save, { token: token, password: password });
    if (answer.ok) {
      form.hidden = true;
      message.textContent = config.done;
      if (config.app) { document.getElementById("app-link").href = config.app; document.getElementById("app").hidden = false; }
    } else {
      failure(answer.json);
    }
  } catch (e) {
    error.textContent = "De server is niet bereikbaar. Probeer het later opnieuw.";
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

/** GET /invite and GET /password. Strict headers: no framing, no referrer, no caching, only our own script. */
fun handlePasswordPage(call: Call, isInvite: Boolean): Response {
    val html = passwordPageHtml(isInvite, siteName(call.env), call.env.APP_URL?.takeIf { it.isNotBlank() })
    return Response(BodyInit(html), ResponseInit(status = 200.toShort(), headers = headersOf(
        "Content-Type" to "text/html; charset=utf-8",
        "Content-Security-Policy" to "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
            "connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'",
        "Referrer-Policy" to "no-referrer",
        "Cache-Control" to "no-store",
        "X-Content-Type-Options" to "nosniff",
    )))
}
