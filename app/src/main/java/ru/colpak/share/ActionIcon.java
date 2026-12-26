package ru.colpak.share;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.widget.ImageButton;
import android.widget.ImageView;

/** Shared 24 dp grid for toolbar actions, selectors and navigation. */
final class ActionIcon extends Drawable {
    enum Kind { LOG, ADD, REFRESH, NEXT, BACK, DOWN, CHECK, BOX, CHECKED, HOME, DEVICES, SEND, SETTINGS }

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int size;

    ActionIcon(Context context, Kind kind, int color) {
        size = Math.round(24 * context.getResources().getDisplayMetrics().density);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.85f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(color);
        switch (kind) {
            case ADD:
                line(5,12,19,12); line(12,5,12,19);
                break;
            case REFRESH:
                path.addArc(3.5f,3.5f,20.5f,20.5f,198,138);
                path.addArc(3.5f,3.5f,20.5f,20.5f,18,138);
                path.moveTo(20,3); path.lineTo(20,8.5f); path.lineTo(14.5f,8.5f);
                path.moveTo(4,21); path.lineTo(4,15.5f); path.lineTo(9.5f,15.5f);
                break;
            case NEXT:
                path.moveTo(9.5f,6.5f); path.lineTo(15,12); path.lineTo(9.5f,17.5f);
                break;
            case BACK:
                path.moveTo(14.5f,6.5f); path.lineTo(9,12); path.lineTo(14.5f,17.5f);
                break;
            case DOWN:
                path.moveTo(6.5f,9.5f); path.lineTo(12,15); path.lineTo(17.5f,9.5f);
                break;
            case CHECK:
                path.moveTo(5,12); path.lineTo(10,17); path.lineTo(19,7.5f);
                break;
            case LOG:
                box(4,2.5f,20,21.5f,3);
                for(int i=0;i<3;i++){path.moveTo(8,8+4*i);path.lineTo(i==2?13:16,8+4*i);}
                break;
            case BOX:
            case CHECKED:
                box(3,3,21,21,5);
                if (kind == Kind.CHECKED) {
                    path.moveTo(7.5f,12); path.lineTo(11,15.5f); path.lineTo(16.5f,9);
                }
                break;
            case HOME:
                path.moveTo(3,10); path.lineTo(12,2.8f); path.lineTo(21,10);
                path.lineTo(21,19); path.quadTo(21,21,19,21); path.lineTo(15,21);
                path.lineTo(15,14); path.lineTo(9,14); path.lineTo(9,21);
                path.lineTo(5,21); path.quadTo(3,21,3,19); path.close();
                break;
            case DEVICES:
                path.moveTo(11,16); path.lineTo(4,16); path.quadTo(2,16,2,14);
                path.lineTo(2,6); path.quadTo(2,4,4,4); path.lineTo(18,4);
                path.quadTo(20,4,20,6); path.lineTo(20,7);
                line(8,16,8,20); line(5,20,11,20);
                box(14,10,22,21,1.8f); line(17.5f,18.5f,18.5f,18.5f);
                break;
            case SEND:
                path.moveTo(2,10.5f); path.lineTo(22,3); path.lineTo(18,21);
                path.lineTo(11,15.5f); path.lineTo(7.5f,18.5f); path.lineTo(8,13);
                path.close(); line(8,13,16,8);
                break;
            case SETTINGS:
                for (int i=0; i<3; i++) {
                    int y=5+7*i, x=i==1 ? 8 : 16;
                    line(3,y,x-2.5f,y); line(x+2.5f,y,21,y);
                    path.addCircle(x,y,2.5f,Path.Direction.CW);
                }
                break;
        }
    }

    private void line(float x,float y,float endX,float endY) {
        path.moveTo(x,y);
        path.lineTo(endX,endY);
    }

    private void box(float l,float t,float r,float b,float radius) {
        path.addRoundRect(l,t,r,b,radius,radius,Path.Direction.CW);
    }

    static ImageButton button(Context context, Kind kind, String label) {
        ImageButton button = new ImageButton(context);
        button.setContentDescription(label);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(0,0,0,0);
        button.setImageDrawable(new ActionIcon(context,kind,0xffEDFFFA));
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(16 * context.getResources().getDisplayMetrics().density);
        surface.setColor(0xff1B2A34);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44BBB4FF),surface,null));
        return button;
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float scale = Math.min(bounds.width(),bounds.height()) / 24f;
        canvas.save();
        canvas.translate(bounds.exactCenterX()-12*scale,bounds.exactCenterY()-12*scale);
        canvas.scale(scale,scale);
        canvas.drawPath(path,stroke);
        canvas.restore();
    }

    void tint(int color) { stroke.setColor(color); }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int alpha) { stroke.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { stroke.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}

