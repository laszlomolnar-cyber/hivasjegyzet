package hu.lacko.hivasjegyzet

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Görgethető terület, ami nem nő nagyobbra a rendelkezésre álló helynél. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    var maxHeightPx: Int = (context.resources.displayMetrics.heightPixels * 0.45f).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // A szülő által adott helynél (teljes képernyőn: a gombok fölötti rész) nem lehet nagyobb,
        // különben a hosszú hívásnapló kitolja a gombokat a képernyőről.
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val size = MeasureSpec.getSize(heightMeasureSpec)
        val h = if (mode == MeasureSpec.UNSPECIFIED)
            MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        else
            MeasureSpec.makeMeasureSpec(minOf(size, maxHeightPx), mode)
        super.onMeasure(widthMeasureSpec, h)
    }
}
