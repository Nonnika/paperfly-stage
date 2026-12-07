package cn.paperfly.workbench.stage

import androidx.compose.runtime.mutableStateOf

/**
 * Content of the Dock popover: either a list of actions with a headline, or an open folder grid.
 *
 * The popover's window/positioning/backdrop work stays in `DockPopover` (it needs the scene's real
 * coordinates and display lists); this object carries only what the Compose panel draws.
 */
internal class DockPopoverState {
    data class Action(
        val icon: cn.paperfly.workbench.ui.WorkbenchIcon.Kind,
        val label: String,
        val danger: Boolean,
    )

    data class Menu(
        val headline: String,
        val iconVersion: Int,
        val actions: List<Action>,
    )

    data class Folder(
        val folderId: String,
        val name: String,
        val tiles: List<Tile>,
    )

    data class Tile(
        val key: String,
        val name: String,
        val available: Boolean,
        val selected: Boolean,
        val iconVersion: Int,
    )

    var menu = mutableStateOf<Menu?>(null)
        private set
    var folder = mutableStateOf<Folder?>(null)
        private set

    /** Set when the folder's icons or selection change, to re-read them. */
    var iconVersion = mutableStateOf(0)
        private set

    fun showMenu(headline: String, actions: List<Action>) {
        folder.value = null
        menu.value = Menu(headline, iconVersion.value, actions)
    }

    fun showFolder(value: Folder) {
        menu.value = null
        folder.value = value
    }

    fun updateFolder(value: Folder): Boolean {
        val current = folder.value ?: return false
        if (current.folderId != value.folderId) return false
        folder.value = value
        return true
    }

    fun bumped(): Int = ++iconVersion.value

    fun clear() {
        menu.value = null
        folder.value = null
    }

    fun showing(): Boolean = menu.value != null || folder.value != null

    /** Tile icons for the open folder, keyed by tile key. */
    var icons: Map<String, android.graphics.drawable.Drawable?> = emptyMap()

    /** Reports an action row tap by label (the stage maps labels to runners). */
    var onAction: ((String) -> Unit)? = null

    /** Reports a folder tile tap. */
    var onSelect: ((String) -> Unit)? = null

    /** Reports a folder tile long press / context click. */
    var onTileMenu: ((String) -> Unit)? = null
}
