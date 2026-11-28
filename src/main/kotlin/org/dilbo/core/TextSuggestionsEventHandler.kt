package org.dilbo.core

import org.tfyh.control.Event
import org.tfyh.control.EventHandlerIF
import org.tfyh.control.EventType

/**
 * Handles the event "suggestText"
 */
object TextSuggestionsEventHandler: EventHandlerIF {

    /**
     * Handle all API and menu events coming in. UI And CLOCK events are handled by the tfyh framework or the
     * UIProvider itself.
     */
    override fun handleEvent(event: Event): Boolean {
        if ((event.type == EventType.UI_EVENT) && (event.name == "suggestText")) {
            FormHandler.singleton().suggestText(event)
            return true
        }
        else
            return false
    }
}