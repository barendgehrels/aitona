package org.barend.aitona.foundation

import generated.AppConfig

object Configuration {
    /** The service, from the generated config (-Pcloud_service_url) */
    val csUrl: String get() = reachableUrl(AppConfig.CLOUD_SERVICE_URL).trimEnd('/')

    /** The showcase: the Viewer without login (-Pviewer_public=true), for a service with VIEWER_PUBLIC */
    val isViewerPublic: Boolean get() = AppConfig.VIEWER_PUBLIC

    /** The name of the site, from SITE_NAME of the service (-Psite_name) */
    val siteName: String get() = AppConfig.SITE_NAME

    /** The title of a web app's page: "<site> Viewer", or "Aitona Viewer" without a site name */
    fun pageTitle(app: String): String = if (siteName.isBlank()) "Aitona $app" else "$siteName $app"
}
