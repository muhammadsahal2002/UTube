package com.adfreetube.app;

import android.content.Context;
import android.widget.ImageView;

/** ImageView that is always 16:9 (width decides height). */
public class RatioImageView extends ImageView {
    public RatioImageView(Context c) {
        super(c);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, (int) (w * 9f / 16f));
    }
}
