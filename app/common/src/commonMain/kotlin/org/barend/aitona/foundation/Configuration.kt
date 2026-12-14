package org.barend.aitona.foundation

import generated.AppConfig

object Configuration {
    /** The service, from the generated config (secret.properties or -Pcloud_service_url) */
    val csUrl: String get() = reachableUrl(AppConfig.CLOUD_SERVICE_URL).trimEnd('/')

    /** The showcase: the Viewer without login (-Pviewer_public=true), for a service with VIEWER_PUBLIC */
    val isViewerPublic: Boolean get() = AppConfig.VIEWER_PUBLIC
}
