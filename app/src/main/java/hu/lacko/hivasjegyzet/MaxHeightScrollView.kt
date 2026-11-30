package hu.lacko.hivasjegyzet

import android.content.Context
import android.util.AttributeSet
import android.widget.ScrollView

/** Görgethető terület, ami legfeljebb a képernyő ~45%-át foglalja el. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    var maxHeightPx: Int = (context.resources.displayMetrics.heightPixels * 0.45f).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, h)
    }
}
