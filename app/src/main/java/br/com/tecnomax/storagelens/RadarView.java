package br.com.tecnomax.storagelens;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class RadarView extends View{
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int green=0xff59e0be;
    RadarView(Context c){super(c);setContentDescription("Radar animado durante a análise");}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*.88f; if(r<=0)return;
        p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(0xff102d34);c.drawCircle(x,y,r,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);p.setColor(0xff32766f);for(int i=1;i<=4;i++)c.drawCircle(x,y,r*i/4f,p);c.drawLine(x-r,y,x+r,y,p);c.drawLine(x,y-r,x,y+r,p);
        float a=(SystemClock.uptimeMillis()%2600L)*360f/2600f;p.setStyle(Paint.Style.FILL);p.setShader(new SweepGradient(x,y,new int[]{0x0059e0be,0x0059e0be,0xaa59e0be},new float[]{0,.72f,1}));c.save();c.rotate(a,x,y);c.drawCircle(x,y,r,p);c.restore();p.setShader(null);p.setColor(green);p.setStrokeWidth(2.5f);c.drawLine(x,y,x+(float)Math.cos(Math.toRadians(a))*r,y+(float)Math.sin(Math.toRadians(a))*r,p);
        for(int i=0;i<7;i++){float t=i*2.39996f;float d=r*(.23f+i*.09f);p.setColor(0xff59e0be);p.setAlpha(70+(int)(185*Math.max(0,Math.cos(t-Math.toRadians(a)))));c.drawCircle(x+(float)Math.cos(t)*d,y+(float)Math.sin(t)*d,4.5f,p);}p.setAlpha(255);c.drawCircle(x,y,5,p);if(isAttachedToWindow()&&isShown())postInvalidateDelayed(32);}
}
