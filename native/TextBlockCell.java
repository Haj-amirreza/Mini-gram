/*
 * This is the source code of Telegram for Android v. 5.x.x
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.Canvas;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

// Mini Gram adaptation uses framework layout, palette and RTL.
public class TextBlockCell extends FrameLayout {

    private TextView textView;
    private boolean needDivider;

    public TextBlockCell(Context context) {
        super(context);

        textView = new TextView(context);
        textView.setTextColor(0xff1d2831);
        textView.setTextDirection(TEXT_DIRECTION_FIRST_STRONG_RTL);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        textView.setGravity((Gravity.START) | Gravity.CENTER_VERTICAL);
        LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP);
        p.setMargins(dp(14),dp(9),dp(14),dp(9));
        addView(textView, p);
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    public void setTextColor(int color) {
        textView.setTextColor(color);
    }

    public void setSize(int size){textView.setTextSize(size);}

    public void setText(CharSequence text, boolean divider) {
        textView.setText(text);
        needDivider = divider;
        setWillNotDraw(!divider);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY), heightMeasureSpec);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (needDivider) {
            android.graphics.Paint stroke = new android.graphics.Paint();
            stroke.setColor(0xffe4e8ea);
            canvas.drawLine(dp(19), getMeasuredHeight()-1, getMeasuredWidth(), getMeasuredHeight()-1, stroke);
        }
    }
}
