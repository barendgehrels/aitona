// The ES module that Cloudflare runs: it hands every request to the Kotlin code.
// ./gradlew :service:build writes the imported file; Kotlin/JS's default module kind is UMD.
import { org } from './build/compileSync/js/main/productionExecutable/kotlin/aitona.js';
// The common passwords that a new password must not be (account/CommonPasswords.kt); a .txt
// import is a Text module in wrangler
import commonPasswords from './passwords/common-passwords.txt';

globalThis.AITONA_COMMON_PASSWORDS = commonPasswords;

export default {
  async fetch(request, env, ctx) {
    return org.barend.aitona.handleRequest(request, env, ctx);
  }
};
