package id.cctv.jateng;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** ImageView dengan rasio tetap 16:9, sudut membulat lewat background + clipToOutline. */
public class AspectImageView extends ImageView {

    public AspectImageView(Context context) {
        super(context);
        init();
    }

    public AspectImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AspectImageView(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        setClipToOutline(true);
        setScaleType(ScaleType.CENTER_CROP);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (width <= 0) width = (int) (getResources().getDisplayMetrics().widthPixels * 0.9f);
        int height = Math.round(width * 9f / 16f);
        setMeasuredDimension(width, height);
    }
}
