package ru.colpak.share;

import android.content.Context;
import android.graphics.*;
import android.view.View;

public final class AmbientView extends View {
    private final Paint light=new Paint();

    public AmbientView(Context context){
        super(context);
        setBackgroundColor(0xff090A11);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){
        if(width<=0 || height<=0)return;
        light.setShader(new RadialGradient(width*.5f,height*.19f,Math.min(width*.92f,height*.64f),
            0xff29235B,0x0029235B,Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas){
        canvas.drawPaint(light);
    }
}
