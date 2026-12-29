package cn.ss0070;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

final class IconView extends View {
    static final int NONE = 0;
    static final int PLAY = 1;
    static final int PAUSE = 2;
    static final int PREVIOUS = 3;
    static final int NEXT = 4;
    static final int BLUETOOTH = 5;
    static final int MUSIC = 6;
    static final int RADIO = 7;
    static final int ROTATE = 8;
    static final int SEARCH = 9;
    static final int REFRESH = 10;
    static final int NOTE = 11;
    static final int CHEVRON_DOWN = 12;
    static final int CHEVRON_UP = 13;
    static final int FOLDER = 14;
    static final int ARTIST = 15;
    static final int ALBUM = 16;
    static final int GRID = 17;
    static final int CHEVRON_LEFT = 18;
    static final int CHEVRON_RIGHT = 19;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int icon = NONE;
    private int color = Ui.TEXT_PRIMARY;

    IconView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setIcon(int icon) {
        if (this.icon == icon) {
            return;
        }
        this.icon = icon;
        invalidate();
    }

    void setColor(int color) {
        if (this.color == color) {
            return;
        }
        this.color = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float size = Math.min(w, h);
        if (size <= 0f || icon == NONE) {
            return;
        }
        float ox = (w - size) * 0.5f;
        float oy = (h - size) * 0.5f;

        paint.reset();
        paint.setAntiAlias(true);
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);

        canvas.save();
        canvas.translate(ox, oy);
        canvas.scale(size, size);

        switch (icon) {
            case PLAY:
                drawPlay(canvas);
                break;
            case PAUSE:
                drawPause(canvas);
                break;
            case PREVIOUS:
                drawPrevious(canvas);
                break;
            case NEXT:
                drawNext(canvas);
                break;
            case BLUETOOTH:
                drawBluetooth(canvas);
                break;
            case MUSIC:
            case NOTE:
                drawMusicNote(canvas);
                break;
            case RADIO:
                drawRadio(canvas);
                break;
            case ROTATE:
                drawRotate(canvas);
                break;
            case SEARCH:
                drawSearch(canvas);
                break;
            case REFRESH:
                drawRefresh(canvas);
                break;
            case CHEVRON_DOWN:
                drawChevron(canvas, false);
                break;
            case CHEVRON_UP:
                drawChevron(canvas, true);
                break;
            case CHEVRON_LEFT:
                drawChevronHorizontal(canvas, false);
                break;
            case CHEVRON_RIGHT:
                drawChevronHorizontal(canvas, true);
                break;
            case FOLDER:
                drawFolder(canvas);
                break;
            case ARTIST:
                drawArtist(canvas);
                break;
            case ALBUM:
                drawAlbum(canvas);
                break;
            case GRID:
                drawGrid(canvas);
                break;
            default:
                break;
        }
        canvas.restore();
    }

    private void drawPlay(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(0.36f, 0.20f);
        path.lineTo(0.80f, 0.50f);
        path.lineTo(0.36f, 0.80f);
        path.close();
        paint.setStrokeWidth(0.06f);
        canvas.drawPath(path, paint);
    }

    private void drawPause(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        rect.set(0.30f, 0.22f, 0.43f, 0.78f);
        canvas.drawRoundRect(rect, 0.055f, 0.055f, paint);
        rect.set(0.57f, 0.22f, 0.70f, 0.78f);
        canvas.drawRoundRect(rect, 0.055f, 0.055f, paint);
    }

    private void drawPrevious(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        rect.set(0.24f, 0.25f, 0.34f, 0.75f);
        canvas.drawRoundRect(rect, 0.04f, 0.04f, paint);
        path.reset();
        path.moveTo(0.76f, 0.22f);
        path.lineTo(0.76f, 0.78f);
        path.lineTo(0.38f, 0.50f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawNext(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        rect.set(0.66f, 0.25f, 0.76f, 0.75f);
        canvas.drawRoundRect(rect, 0.04f, 0.04f, paint);
        path.reset();
        path.moveTo(0.24f, 0.22f);
        path.lineTo(0.24f, 0.78f);
        path.lineTo(0.62f, 0.50f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawBluetooth(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        path.reset();
        path.moveTo(0.50f, 0.13f);
        path.lineTo(0.50f, 0.87f);
        path.moveTo(0.50f, 0.13f);
        path.lineTo(0.73f, 0.34f);
        path.lineTo(0.27f, 0.66f);
        path.moveTo(0.50f, 0.87f);
        path.lineTo(0.73f, 0.66f);
        path.lineTo(0.27f, 0.34f);
        canvas.drawPath(path, paint);
    }

    private void drawMusicNote(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        canvas.save();
        canvas.rotate(-22f, 0.36f, 0.70f);
        rect.set(0.18f, 0.61f, 0.52f, 0.79f);
        canvas.drawOval(rect, paint);
        canvas.restore();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        path.reset();
        path.moveTo(0.46f, 0.69f);
        path.lineTo(0.46f, 0.19f);
        path.lineTo(0.74f, 0.27f);
        path.lineTo(0.74f, 0.45f);
        canvas.drawPath(path, paint);
    }

    private void drawRadio(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.075f);
        rect.set(0.14f, 0.40f, 0.86f, 0.87f);
        canvas.drawRoundRect(rect, 0.10f, 0.10f, paint);
        canvas.drawLine(0.31f, 0.40f, 0.21f, 0.14f, paint);

        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(0.36f, 0.635f, 0.095f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.065f);
        canvas.drawLine(0.56f, 0.555f, 0.74f, 0.555f, paint);
        canvas.drawLine(0.56f, 0.635f, 0.74f, 0.635f, paint);
        canvas.drawLine(0.56f, 0.715f, 0.74f, 0.715f, paint);
    }

    private void drawRotate(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        rect.set(0.20f, 0.20f, 0.80f, 0.80f);
        canvas.drawArc(rect, 20f, 300f, false, paint);

        paint.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(0.65f, 0.16f);
        path.lineTo(0.84f, 0.18f);
        path.lineTo(0.79f, 0.36f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawSearch(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        rect.set(0.18f, 0.18f, 0.62f, 0.62f);
        canvas.drawOval(rect, paint);
        canvas.drawLine(0.56f, 0.56f, 0.82f, 0.82f, paint);
    }

    private void drawRefresh(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        rect.set(0.20f, 0.20f, 0.80f, 0.80f);
        canvas.drawArc(rect, -150f, 285f, false, paint);

        paint.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(0.72f, 0.72f);
        path.lineTo(0.86f, 0.64f);
        path.lineTo(0.84f, 0.82f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawChevron(Canvas canvas, boolean up) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.10f);
        float top = up ? 0.64f : 0.36f;
        float bottom = up ? 0.36f : 0.64f;
        canvas.drawLine(0.22f, top, 0.50f, bottom, paint);
        canvas.drawLine(0.78f, top, 0.50f, bottom, paint);
    }

    private void drawChevronHorizontal(Canvas canvas, boolean right) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.11f);
        float left = right ? 0.38f : 0.62f;
        float tip = right ? 0.62f : 0.38f;
        canvas.drawLine(left, 0.20f, tip, 0.50f, paint);
        canvas.drawLine(left, 0.80f, tip, 0.50f, paint);
    }

    private void drawFolder(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        path.reset();
        path.moveTo(0.13f, 0.30f);
        path.quadTo(0.13f, 0.21f, 0.22f, 0.21f);
        path.lineTo(0.38f, 0.21f);
        path.lineTo(0.47f, 0.30f);
        path.lineTo(0.78f, 0.30f);
        path.quadTo(0.87f, 0.30f, 0.87f, 0.39f);
        path.lineTo(0.87f, 0.70f);
        path.quadTo(0.87f, 0.80f, 0.78f, 0.80f);
        path.lineTo(0.22f, 0.80f);
        path.quadTo(0.13f, 0.80f, 0.13f, 0.70f);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void drawArtist(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        rect.set(0.354f, 0.125f, 0.646f, 0.604f);
        canvas.drawRoundRect(rect, 0.145f, 0.145f, paint);
        rect.set(0.229f, 0.229f, 0.771f, 0.771f);
        canvas.drawArc(rect, 0f, 180f, false, paint);
        canvas.drawLine(0.50f, 0.75f, 0.50f, 0.875f, paint);
        canvas.drawLine(0.367f, 0.875f, 0.633f, 0.875f, paint);
    }

    private void drawAlbum(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        canvas.drawCircle(0.50f, 0.50f, 0.375f, paint);
        canvas.drawCircle(0.50f, 0.50f, 0.108f, paint);
    }

    private void drawGrid(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(0.085f);
        rect.set(0.146f, 0.146f, 0.437f, 0.437f);
        canvas.drawRoundRect(rect, 0.071f, 0.071f, paint);
        rect.set(0.563f, 0.146f, 0.854f, 0.437f);
        canvas.drawRoundRect(rect, 0.071f, 0.071f, paint);
        rect.set(0.146f, 0.563f, 0.437f, 0.854f);
        canvas.drawRoundRect(rect, 0.071f, 0.071f, paint);
        rect.set(0.563f, 0.563f, 0.854f, 0.854f);
        canvas.drawRoundRect(rect, 0.071f, 0.071f, paint);
    }
}
