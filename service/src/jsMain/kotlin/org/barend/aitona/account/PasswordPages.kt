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
// (/password). The HTML of each page is a template in R2, per language and per tree (loadTemplate,
// texts/invite-page.en.html, texts/password-page.nl.html, …; samples in service/texts). The template
// holds all the wording of the page (Templates.kt). The language is the one of ?lang=, else the
// browser's, else English. The token is in the fragment
// (#token=…): the browser never sends it, so it reaches no log. A GET changes nothing, so the link
// scanners of mail programs don't use the token up.
//
// The placeholders of a template are {name}; the values are escaped, except {script}:
//   {lang}, {site}          the language and the site name
//   {min}, {max}            the minimum and maximum length of a password
//   {script}                the script of the page with its config: put it at the end of the body
// (The {?name}…{/name} blocks are described in Templates.kt.)
// The script needs some messages at runtime (e.g. "Dear {name}." or the errors). They are hidden
// elements in the template, with the attribute data-text="<name>" (see the samples). The script fills
// {email}, {name} and {inviter} in them itself; other {…} are left as they are.
// Keep the ids of the elements (message, form, username, password, repeat, error, save, app,
// app-link): the script uses them.

const val TEMPLATE_INVITE = "invite-page"
const val TEMPLATE_PASSWORD = "password-page"

private const val PAGE_NONCE_BYTES = 16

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
            c.code < 0x20 || c == ' ' || c == ' ' -> append("\\u" + c.code.toString(16).padStart(4, '0'))
            else -> append(c)
        }
    }
    append('"')
}

/** The HTML of a password page: [template] with the site name, the language and the script of the page */
fun passwordPageHtml(
    isInvite: Boolean,
    siteName: String,
    studioUrl: String?,
    language: String,
    template: String,
    nonce: String = "",
): String {
    val config = """{"endpoint":${jsonString("/" + if (isInvite) PAGE_INVITE else PAGE_PASSWORD)},"invite":$isInvite,""" +
        """"min":$PASSWORD_MIN_LENGTH,"app":${studioUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { jsonString(it) } ?: "null"},""" +
        // The router's paths and the service's codes, so the script never repeats them
        """"info":${jsonString("/$PATH_INFO")},"save":${jsonString("/" + if (isInvite) PATH_ACCEPT else PATH_SET)},""" +
        """"codes":{"link":$ERROR_CODE_PASSWORD_LINK,"rules":$ERROR_CODE_PASSWORD_RULES,"tooMany":$ERROR_CODE_TOO_MANY_REQUESTS}}"""
    // Only this script runs: its nonce is in the Content-Security-Policy header of the answer
    val script = "<script nonce=\"${escapeHtml(nonce)}\">\nconst config = $config;\n$PAGE_SCRIPT</script>"
    return fillTemplate(template, mapOf(
        "lang" to escapeHtml(language),
        "site" to escapeHtml(siteName),
        "min" to PASSWORD_MIN_LENGTH.toString(),
        "max" to PASSWORD_MAX_LENGTH.toString(),
        "script" to script,
    ))
}

/** The script of the page; it reads its messages from the template and its endpoints from the config above it */
private const val PAGE_SCRIPT = """// The messages of the template, by their data-text name
const t = {};
for (const element of document.querySelectorAll("[data-text]")) t[element.dataset.text] = element.textContent;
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
"""

/**
 * GET /invite and GET /password, in the language of ?lang=, else the browser's, else English.
 * Strict headers: no framing, no referrer, no caching, only our own script.
 */
suspend fun handlePasswordPage(call: Call, isInvite: Boolean): Response {
    val language = languageCode(call.url.searchParams.get(LANGUAGE_PARAMETER))
        ?: firstAcceptedLanguage(call.request.headers.get("Accept-Language"))
    val page = loadTemplate(call.env, if (isInvite) TEMPLATE_INVITE else TEMPLATE_PASSWORD, language)
    // Only the page's own script runs: it carries this answer's nonce, which nothing else can know
    val nonce = base64Url.encode(randomBytes(PAGE_NONCE_BYTES))
    val html = passwordPageHtml(isInvite, siteName(call.env), studioUrl(call.env), page.language, page.html, nonce)
    return Response(BodyInit(html), ResponseInit(status = 200.toShort(), headers = headersOf(
        "Content-Type" to "text/html; charset=utf-8",
        "Content-Language" to page.language,
        "Content-Security-Policy" to "default-src 'none'; script-src 'nonce-$nonce'; style-src 'unsafe-inline'; " +
            "connect-src 'self'; form-action 'none'; frame-ancestors 'none'; base-uri 'none'",
        "Cross-Origin-Opener-Policy" to "same-origin",
        "Referrer-Policy" to "no-referrer",
        "Cache-Control" to "no-store",
        "X-Content-Type-Options" to "nosniff",
    )))
}
