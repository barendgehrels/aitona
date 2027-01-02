package org.barend.aitona.foundation

import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.ImagesBinding
import org.barend.aitona.cloudflare.R2Bucket
import org.barend.aitona.cloudflare.RateLimiter

/** Everything the worker gets from Cloudflare: every property nullable. */
external interface Env {
    val ALLOWED_ORIGIN: String?       // var: the web apps' origins, comma-separated
    val VIEWER_PUBLIC: Boolean?       // var: true: the Viewer for anyone, without login; only for public data
    val WORKER_URL: String?           // var: the worker's own address, for the links in the emails
    val SITE_NAME: String?            // var: the name in the emails and on the password pages
    val MAIL_FROM: String?            // var: the sender of the emails, on a domain verified in Resend
    val STUDIO_URL: String?           // var, optional: the Studio, linked from the password pages; by default WORKER_URL/studio/
    val FIRST_ADMIN_EMAIL: String?    // var: the address the login screen invites while there is no active administrator
    val PASSWORD_ITERATIONS: String?  // var, optional: PBKDF2 iterations, 100,000 by default
    val ALLOW_REPLACING_IMPORT: Boolean? // var, optional: true allows an import that replaces all data, also when there is data
    val MAX_MEDIA_BYTES: Int?         // var, optional: the largest media file in bytes, 4 MB (4194304) by default
    val HAS_NOTES: Boolean?           // var, optional: false hides the notes; true by default
    val HAS_SOURCES: Boolean?         // var, optional: false hides the sources; true by default
    val HAS_DOCUMENTS: Boolean?       // var, optional: false hides the documents; true by default
    val HAS_GEDCOM: Boolean?          // var, optional: false hides the GEDCOM export and import; true by default
    val TOKEN_SECRET: String?         // secret: signs the access tokens
    val TOKEN_SECRET_PREVIOUS: String? // secret, only while rotating: the tokens of the old one stay valid
    val RESEND_API_KEY: String?       // secret: sends the emails; locally optional (then to the log)
    val MEDIA_LINK_SECRET: String?    // secret: signs the short-lived links of originals
    val DB: D1Database?               // binding: [[d1_databases]]
    val MEDIA: R2Bucket?              // binding: [[r2_buckets]], the media files
    val IMAGES: ImagesBinding?        // binding: [images], for the display copies of images
    val LOGIN_LIMITER: RateLimiter?   // binding: [[ratelimits]], /login per IP and per address, /change_password per user; the links per IP
    val ACCOUNT_LIMITER: RateLimiter? // binding: [[ratelimits]], /password_reset per IP; invites per administrator
    val MAIL_LIMITER: RateLimiter?    // binding: [[ratelimits]], the emails of the service: the resets, and the invites apart
    val READ_LIMITER: RateLimiter?    // binding: [[ratelimits]], /tree and the links of originals and documents, per user (else IP)
    val UPLOAD_LIMITER: RateLimiter?  // binding: [[ratelimits]], media uploads per user
    val EXPORT_LIMITER: RateLimiter?  // binding: [[ratelimits]], /export per user (else IP)
}

const val ENV_WORKER_URL = "WORKER_URL"
const val ENV_MAIL_FROM = "MAIL_FROM"
const val ENV_TOKEN_SECRET = "TOKEN_SECRET"
const val ENV_RESEND_API_KEY = "RESEND_API_KEY"
const val ENV_MEDIA_LINK_SECRET = "MEDIA_LINK_SECRET"
