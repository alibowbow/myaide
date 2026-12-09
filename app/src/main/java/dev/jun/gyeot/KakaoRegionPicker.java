package dev.jun.gyeot;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.Consumer;

/** One drag on the visible Kakao window. Output coordinates are in the display's coordinate space. */
final class KakaoRegionPicker extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect local=new Rect();
    private final int minimum;
    private final Consumer<Rect> picked;
    private float x,y;
    private boolean dragging;

    KakaoRegionPicker(Context context,Consumer<Rect> picked) {
        super(context);
        this.picked=picked;
        minimum=Math.round(24*getResources().getDisplayMetrics().density);
        setContentDescription("읽을 대화 영역 선택"); setClickable(true);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> { x=e.getX(); y=e.getY(); dragging=true; local.setEmpty(); }
            case MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!dragging) return true;
                local.set(Math.round(Math.min(x,e.getX())),Math.round(Math.min(y,e.getY())),
                    Math.round(Math.max(x,e.getX())),Math.round(Math.max(y,e.getY())));
                if (e.getActionMasked()==MotionEvent.ACTION_UP) {
                    dragging=false;
                    if (local.width()>=minimum && local.height()>=minimum) {
                        int[] at=new int[2]; getLocationOnScreen(at);
                        Rect selection=new Rect(local); selection.offset(at[0],at[1]); picked.accept(selection);
                    } else local.setEmpty();
                }
            }
            case MotionEvent.ACTION_CANCEL -> { dragging=false; local.setEmpty(); }
        }
        invalidate(); return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        int save=canvas.save();
        if (!local.isEmpty()) canvas.clipOutRect(local);
        canvas.drawColor(0x66000000); canvas.restoreToCount(save);
        if (!local.isEmpty()) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3*getResources().getDisplayMetrics().density);
            paint.setColor(0xffffffff); canvas.drawRect(local,paint);
        }
    }
}
