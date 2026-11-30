package hu.lacko.hivasjegyzet

import android.content.Context

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("beallitasok", Context.MODE_PRIVATE)

    /** Minden hívásnál mutassa (ne csak a jegyzetelt számoknál). */
    fun showForAll(ctx: Context) = sp(ctx).getBoolean("show_all", true)
    fun setShowForAll(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_all", v).apply()

    /** Kimenő hívásnál is ugorjon fel. */
    fun showOutgoing(ctx: Context) = sp(ctx).getBoolean("show_out", true)
    fun setShowOutgoing(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("show_out", v).apply()

    /** Hívás után maradjon fent jegyzetíráshoz. */
    fun afterCall(ctx: Context) = sp(ctx).getBoolean("after_call", true)
    fun setAfterCall(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("after_call", v).apply()

    /** Hány perc után tűnjön el magától a hívás vége után (0 = soha). */
    fun autoHideMin(ctx: Context) = sp(ctx).getInt("auto_hide", 3)
    fun setAutoHideMin(ctx: Context, v: Int) = sp(ctx).edit().putInt("auto_hide", v).apply()

    fun overlayY(ctx: Context) = sp(ctx).getInt("overlay_y", 120)
    fun setOverlayY(ctx: Context, v: Int) = sp(ctx).edit().putInt("overlay_y", v).apply()
}
