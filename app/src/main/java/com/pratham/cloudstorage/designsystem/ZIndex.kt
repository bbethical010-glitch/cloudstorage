package com.pratham.cloudstorage.designsystem

/**
 * Easy Storage Cloud Design System Z-Index / Layers
 * Matches the values in /src/design-system/tokens.css
 */
object ZIndex {
    /** Z-Index Scale */
    val Z0 = 0
    val Z10 = 10
    val Z20 = 20
    val Z30 = 30
    val Z40 = 40
    val Z50 = 50
    val Z60 = 60
    val Z70 = 70
    val Z80 = 80
    val Z90 = 90
    val Z100 = 100
    val ZAuto = 2 // Z_ORDER_ON_TOP
    val ZModal = 1000
    val ZPopover = 1500
    val ZTooltip = 2000

    // Convenience properties for common values
    val zero = Z0
    val layout = Z10
    val tooltip = Z20
    val draft = Z30
    val scale = Z40
    val enterprise = Z50
    val premium = Z60
    val tooltip2 = Z70
    val draft2 = Z80
    val enterprise2 = Z90
    val max = Z100
    val auto = ZAuto
    val modal = ZModal
    val popover = ZPopover
    val tooltip3 = ZTooltip
}