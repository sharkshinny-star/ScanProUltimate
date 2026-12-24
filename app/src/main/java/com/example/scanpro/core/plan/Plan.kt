package com.example.scanpro.core.plan

import android.app.Activity
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the person's plan includes (F807). Every "may this tool be used?" in the app goes through this one interface, so
 * no screen decides for itself and a paid tier can be switched on in one place.
 *
 * **Today everything is free**: the app ships with [FreePlan] and nothing else, there is no billing code in the build, no
 * billing permission and no purchase. The paid plan that would replace it is kept outside the build, in
 * `docs/planning/plus/`, with the steps to switch it on in `docs/planning/PLUS_SWITCH_ON.md`.
 */
interface Plan {
    /** True when the tool with this id (as in the tool catalogue: "edit_pdf", "translate") may be opened now. */
    fun allows(toolId: String): Boolean

    /** True once Plus is owned on this phone. */
    val owned: StateFlow<Boolean>

    /** The price as the store words it ("₹249.00"), or null while it is not known (offline, the store has not answered). */
    val price: StateFlow<String?>

    /** Starts the purchase from [activity]. The store's own sheet takes over; [owned] changes when it is done. */
    fun buy(activity: Activity)

    /** Asks the store again what this account has bought (a new phone, a reinstall). */
    fun restore()
}

/** Everything is free. The only plan in the build. */
object FreePlan : Plan {
    override fun allows(toolId: String) = true
    override val owned: StateFlow<Boolean> = MutableStateFlow(false)
    override val price: StateFlow<String?> = MutableStateFlow(null)
    override fun buy(activity: Activity) = Unit
    override fun restore() = Unit
}

/** The plan in force. [FreePlan] unless the app's root provides another (which nothing does today). */
val LocalPlan = staticCompositionLocalOf<Plan> { FreePlan }
