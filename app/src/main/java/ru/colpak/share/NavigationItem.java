package ru.colpak.share;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

public final class NavigationItem extends View {
    private final Paint p=new Paint(3);private final ActionIcon icon;private final String label;
    private android.animation.ValueAnimator motion;private float emphasis;
    public void finish(){if(motion!=null){motion.cancel();motion=null;}emphasis=isSelected()?1:0;invalidate();}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
    private int blend(int a,int b){return Color.rgb((int)(Color.red(a)+(Color.red(b)-Color.red(a))*emphasis),(int)(Color.green(a)+(Color.green(b)-Color.green(a))*emphasis),(int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*emphasis));}
    public NavigationItem(Context c,int kind,String label){super(c);ActionIcon.Kind[] icons={ActionIcon.Kind.HOME,ActionIcon.Kind.DEVICES,ActionIcon.Kind.SEND,ActionIcon.Kind.SETTINGS};
        icon=new ActionIcon(c,icons[kind],0xffB2B1C1);this.label=label;setContentDescription(label);setClickable(true);setFocusable(true);}
    @Override public void setSelected(boolean selected){if(selected==isSelected())return;super.setSelected(selected);if(motion!=null)motion.cancel();if(!isAttachedToWindow() || !android.animation.ValueAnimator.areAnimatorsEnabled()){emphasis=selected?1:0;invalidate();return;}motion=android.animation.ValueAnimator.ofFloat(emphasis,selected?1:0);motion.setDuration(230);motion.setInterpolator(new android.view.animation.DecelerateInterpolator());motion.addUpdateListener(a->{emphasis=(float)a.getAnimatedValue();invalidate();});motion.start();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");info.setSelected(isSelected());}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float d=getResources().getDisplayMetrics().density;
        float center=getWidth()/2f;
        int left=Math.round(center-12*d),top=Math.round((14-3*emphasis)*d);
        icon.setBounds(left,top,left+icon.getIntrinsicWidth(),top+icon.getIntrinsicHeight());
        icon.tint(blend(0xffB2B1C1,0xffFFC178));
        icon.draw(canvas);
        p.setColor(blend(0xffB2B1C1,0xffFFF9EF));
        p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        p.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);
        float width=p.measureText(label);
        if(width>getWidth()-6*d)p.setTextSize(p.getTextSize()*(getWidth()-6*d)/width);
        p.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label,center,49*d-(p.ascent()+p.descent())/2,p);
    }
}

