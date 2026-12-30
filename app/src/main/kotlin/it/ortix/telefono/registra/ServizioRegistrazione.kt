package it.ortix.telefono.registra

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Non legge lo schermo né gli eventi. Esiste perché Android lascia sentire il microfono durante una chiamata
 * solo alle app di sistema o con un servizio di accessibilità acceso.
 */
class ServizioRegistrazione : AccessibilityService() {
    override fun onAccessibilityEvent(evento: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
