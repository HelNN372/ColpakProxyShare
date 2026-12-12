package ru.colpak.share;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

public final class NavigationItem extends View {
    private final Paint p=new Paint(3);private final int kind;private final String label;
    private android.animation.ValueAnimator motion;private float emphasis;
    public void finish(){if(motion!=null){motion.cancel();motion=null;}emphasis=isSelected()?1:0;invalidate();}
    @Override protected void onDetachedFromWindow(){finish();super.onDetachedFromWindow();}
    private int blend(int a,int b){return Color.rgb((int)(Color.red(a)+(Color.red(b)-Color.red(a))*emphasis),(int)(Color.green(a)+(Color.green(b)-Color.green(a))*emphasis),(int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*emphasis));}
    public NavigationItem(Context c,int kind,String label){super(c);this.kind=kind;this.label=label;setContentDescription(label);setClickable(true);setFocusable(true);}
    @Override public void setSelected(boolean selected){if(selected==isSelected())return;super.setSelected(selected);if(motion!=null)motion.cancel();if(!isAttachedToWindow() || !android.animation.ValueAnimator.areAnimatorsEnabled()){emphasis=selected?1:0;invalidate();return;}motion=android.animation.ValueAnimator.ofFloat(emphasis,selected?1:0);motion.setDuration(230);motion.setInterpolator(new android.view.animation.DecelerateInterpolator());motion.addUpdateListener(a->{emphasis=(float)a.getAnimatedValue();invalidate();});motion.start();}
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName("android.widget.Button");info.setSelected(isSelected());}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float d=getResources().getDisplayMetrics().density,x=getWidth()/2f;canvas.save();canvas.translate(x,(26-emphasis*2)*d);canvas.scale(d*(1+.08f*emphasis),d*(1+.04f*emphasis));
        p.setStyle(Paint.Style.FILL);
        p.setColor(blend(0xffAAADC3,0xffBBB4FF));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        if(kind==0){canvas.drawArc(-9,-9,9,9,-48,276,false,p);canvas.drawLine(0,-12,0,0,p);}
        if(kind==1){canvas.drawCircle(-8,0,3,p);canvas.drawCircle(8,-8,3,p);canvas.drawCircle(8,8,3,p);canvas.drawLine(-5,-2,5,-7,p);canvas.drawLine(-5,2,5,7,p);}
        if(kind==2){Path path=new Path();path.moveTo(-11,-2);path.lineTo(12,-10);path.lineTo(8,11);path.lineTo(0,5);path.lineTo(-4,9);path.lineTo(-4,1);path.close();canvas.drawPath(path,p);canvas.drawLine(-4,1,8,-6,p);canvas.drawLine(0,5,8,-6,p);}
        if(kind==3){for(int i=0;i<3;i++){float y=-8+i*8;canvas.drawLine(-10,y,10,y,p);p.setStyle(Paint.Style.FILL);canvas.drawCircle(i==1?-4:4,y,3,p);p.setStyle(Paint.Style.STROKE);}}
        canvas.restore();p.setStyle(Paint.Style.FILL);p.setColor(blend(0xffAAADC3,0xffF6F5FF));p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(11*getResources().getDisplayMetrics().scaledDensity);p.setTextAlign(Paint.Align.CENTER);canvas.drawText(label,x,getHeight()-11*d,p);
    }
}
