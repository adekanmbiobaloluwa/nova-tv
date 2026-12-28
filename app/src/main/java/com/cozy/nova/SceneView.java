package com.cozy.nova;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Sample full-screen artwork. Real movie backdrops replace this in the next step. */
class SceneView extends View {
  private static final int[][] COLORS = {
      {0xFF8A3F5C, 0xFFFFC26B, 0xFF5B2A52, 0xFF24132F},
      {0xFF1F5F8B, 0xFFFFE9A8, 0xFF17606A, 0xFF082A31},
      {0xFF2A1B4D, 0xFFFF6F61, 0xFF1D1238, 0xFF0B0718}};
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private int scene;

  SceneView(Context c) { super(c); }

  private Bitmap photo;

  void show(int i) { scene = i; photo = null; invalidate(); }

  void show(Bitmap b) { photo = b; invalidate(); }

  @Override protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight();
    if (photo != null) {
      float s = Math.max(w / photo.getWidth(), h / photo.getHeight());
      float pw = photo.getWidth() * s, ph = photo.getHeight() * s;
      paint.setShader(null);
      paint.setColor(Color.BLACK);
      paint.setFilterBitmap(true);
      c.drawBitmap(photo, null, new RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), paint);
      shade(c, w, h);
      return;
    }
    int[] k = COLORS[scene];
    c.drawColor(k[0]);
    paint.setShader(null);
    paint.setColor(k[1]);
    c.drawCircle(w * .72f, h * .39f, h * .24f, paint);
    paint.setColor(k[2]);
    Path far = new Path();
    far.moveTo(0, h * .72f);
    far.lineTo(w * .19f, h * .48f);
    far.lineTo(w * .32f, h * .65f);
    far.lineTo(w * .50f, h * .41f);
    far.lineTo(w * .68f, h * .70f);
    far.lineTo(w * .83f, h * .52f);
    far.lineTo(w, h * .67f);
    far.lineTo(w, h);
    far.lineTo(0, h);
    c.drawPath(far, paint);
    paint.setColor(k[3]);
    Path near = new Path();
    near.moveTo(0, h * .85f);
    near.cubicTo(w * .21f, h * .70f, w * .42f, h * .87f, w * .62f, h * .81f);
    near.cubicTo(w * .78f, h * .77f, w * .89f, h * .70f, w, h * .76f);
    near.lineTo(w, h);
    near.lineTo(0, h);
    c.drawPath(near, paint);
    shade(c, w, h);
  }

  /** Darkens the left and bottom so words stay readable over any artwork. */
  private void shade(Canvas c, float w, float h) {
    paint.setColor(Color.BLACK);
    paint.setShader(new LinearGradient(0, 0, w * .75f, 0, 0xE004040A, 0x0004040A, Shader.TileMode.CLAMP));
    c.drawRect(0, 0, w, h, paint);
    paint.setShader(new LinearGradient(0, h * .55f, 0, h, 0x0004040A, 0xC004040A, Shader.TileMode.CLAMP));
    c.drawRect(0, h * .55f, w, h, paint);
    paint.setShader(null);
  }
}
