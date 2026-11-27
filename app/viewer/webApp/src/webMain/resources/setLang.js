// Dev-only helper: override the browser language for testing, via a ?language= query parameter.
//   index.html?language=nl   -> the app in Dutch
//   index.html?language=de   -> the app in German
// With no ?language=, nothing is overridden and the real browser language is used (production behaviour).
//
// Must load before webApp.js, so the override is in place when Compose reads navigator.language.
(function () {
    const language = new URLSearchParams(window.location.search).get("language");
    if (!language) return;

    Object.defineProperty(window.navigator, "languages", { value: [language], configurable: true });
    Object.defineProperty(window.navigator, "language", { value: language, configurable: true });
})();
