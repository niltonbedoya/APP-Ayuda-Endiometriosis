package com.ayudaendo.shared.wellness

/**
 * WEL-1 content shared by both apps. The "Cuándo consultar" page is static: it shows general information only,
 * works offline and never reads the user's records. Its copy lives in each app's string resources.
 */
object WellnessContent {
    /** The general emergency number in Spain and the EU, the only number the page shows. */
    const val EMERGENCY_NUMBER: String = "112"

    /** The dialer URI both apps open: it prefills [EMERGENCY_NUMBER] and never places the call itself. */
    const val DIAL_URI: String = "tel:$EMERGENCY_NUMBER"
}
