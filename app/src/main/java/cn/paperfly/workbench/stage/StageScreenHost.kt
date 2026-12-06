package cn.paperfly.workbench.stage

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Everything the scene needs from the Activity it lives in.
 *
 * The scene is a plain view, so it cannot start other screens by itself. Routing it through this
 * contract keeps the Activity in charge of navigation and result handling while the scene stays
 * focused on rendering live windows.
 */
internal interface StageScreenHost {
    /** The scene ended; show home again. */
    fun onStageLeave()

    fun onStageBackgroundImagePick(intent: Intent)

    fun onStageToast(message: String)
}

/** Wires the Activity's picker contract to [StageScreen.onBackgroundImagePicked]. */
internal class StageImagePicker(
    private val activity: ComponentActivity,
    private val onPicked: (resultCode: Int, data: Intent?) -> Unit,
) {
    private val launcher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            onPicked(result.resultCode, result.data)
        }

    fun launch(intent: Intent) = launcher.launch(intent)
}
