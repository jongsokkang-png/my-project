package app.twinfile;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

/** 24x24 격자 위에 직접 그리는 아이콘. */
final class Ic extends Drawable {
    static final int FOLDER = 0, FOLDER_OPEN = 1, FILE = 2, IMAGE = 3, AUDIO = 4, VIDEO = 5, TEXT = 6, ZIP = 7, APK = 8, PDF = 9,
            PHONE = 10, SD = 11, CLOUD = 12, WARN = 13,
            COPY = 20, MOVE = 21, DELETE = 22, RENAME = 23, NEWDIR = 24, PACK = 25, SHARE = 26, SELECT = 27, INFO = 28, SWAP = 29,
            SEARCH = 30, SORT = 31, MORE = 32, REFRESH = 33, OPEN = 34, CHECK_ON = 35, CHECK_OFF = 36, UPLOAD = 37, DOWNLOAD = 38, EYE = 39;

    final int type;
    final int color;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Canvas c;

    Ic(int type, int color) {
        this.type = type;
        this.color = color;
    }

    static Ic file(int type) {
        return new Ic(type, 0xFFFFFFFF);
    }

    @Override public void draw(Canvas canvas) {
        c = canvas;
        int save = c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        paint();
        c.restoreToCount(save);
    }

    private void fill(int col) { p.setStyle(Paint.Style.FILL); p.setColor(col); }
    private void line(int col, float w) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setColor(col); }
    private void poly(boolean close, float... a) {
        path.rewind();
        path.moveTo(a[0], a[1]);
        for (int i = 2; i < a.length; i += 2) path.lineTo(a[i], a[i + 1]);
        if (close) path.close();
        c.drawPath(path, p);
    }
    private void rr(float l, float t, float r, float b, float rad) { c.drawRoundRect(new RectF(l, t, r, b), rad, rad, p); }

    private void sheet(int body, int band, String label) {
        fill(body);
        poly(true, 5, 2, 15, 2, 19.5f, 6.5f, 19.5f, 22, 5, 22);
        fill(0x40000000);
        poly(true, 15, 2, 19.5f, 6.5f, 15, 6.5f);
        if (label != null) {
            fill(band);
            rr(3, 12, 21.5f, 19, 1);
            fill(0xFFFFFFFF);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(5.6f);
            c.drawText(label, 12.25f, 17.5f, p);
        }
    }

    private void folder(boolean open) {
        fill(0xFFD9971E);
        path.rewind();
        path.addRoundRect(new RectF(2, 4, 11, 12), 1.5f, 1.5f, Path.Direction.CW);
        path.addRoundRect(new RectF(2, 6, 22, 20), 1.5f, 1.5f, Path.Direction.CW);
        c.drawPath(path, p);
        fill(0xFFFFCA4B);
        if (open) poly(true, 5.5f, 10, 23.5f, 10, 20.8f, 20, 2.4f, 20);
        else rr(2, 8.2f, 22, 20, 1.5f);
    }

    private void paint() {
        switch (type) {
            case FOLDER: folder(false); break;
            case FOLDER_OPEN: folder(true); break;
            case FILE: sheet(0xFFCFD8DC, 0, null); break;
            case TEXT:
                sheet(0xFFECEFF1, 0, null);
                line(0xFF78909C, 1.2f);
                for (int y = 10; y <= 18; y += 3) c.drawLine(8, y, y == 18 ? 13 : 16.5f, y, p);
                break;
            case PDF: sheet(0xFFECEFF1, 0xFFD32F2F, "PDF"); break;
            case ZIP: sheet(0xFFFFE0B2, 0xFF8D5A2B, "ZIP"); break;
            case APK: sheet(0xFFDCEDC8, 0xFF558B2F, "APK"); break;
            case IMAGE:
                fill(0xFF4FC3F7); rr(2, 4, 22, 20, 1.5f);
                fill(0xFFFFF176); c.drawCircle(7.5f, 9, 2, p);
                fill(0xFF388E3C); poly(true, 2, 19, 9, 12, 13, 16, 16.5f, 12.5f, 22, 18, 22, 20, 2, 20);
                break;
            case AUDIO:
                fill(0xFF7E57C2); rr(2.5f, 2.5f, 21.5f, 21.5f, 3);
                fill(0xFFFFFFFF); c.drawCircle(9, 16.5f, 2.5f, p); c.drawCircle(16, 14.8f, 2.5f, p);
                line(0xFFFFFFFF, 1.5f); poly(false, 10.8f, 16.5f, 10.8f, 8, 17.8f, 6.3f, 17.8f, 14.8f);
                break;
            case VIDEO:
                fill(0xFFE53935); rr(2, 4.5f, 22, 19.5f, 2.5f);
                fill(0xFFFFFFFF); poly(true, 9.5f, 8, 16.5f, 12, 9.5f, 16);
                break;
            case PHONE:
                fill(0xFF90A4AE); rr(6, 1.5f, 18, 22.5f, 2);
                fill(0xFF29B6F6); c.drawRect(7.5f, 4.5f, 16.5f, 18.5f, p);
                fill(0xFF263238); c.drawCircle(12, 20.5f, 0.9f, p);
                break;
            case SD:
                fill(0xFF78909C); poly(true, 9, 2, 19, 2, 19, 22, 5, 22, 5, 6);
                fill(0xFFFFD54F);
                for (int x = 9; x <= 15; x += 3) c.drawRect(x, 4, x + 1.7f, 8, p);
                break;
            case CLOUD:
                fill(color); c.drawCircle(8, 14, 4.5f, p); c.drawCircle(13, 10.5f, 5.5f, p); c.drawCircle(18, 14.7f, 3.8f, p);
                c.drawRect(8, 13, 18, 18.5f, p);
                break;
            case WARN:
                fill(0xFFFFB300); poly(true, 12, 3, 22, 20.5f, 2, 20.5f);
                line(0xFF263238, 1.8f); c.drawLine(12, 9, 12, 14.5f, p); c.drawPoint(12, 17.5f, p);
                break;
            case COPY:
                line(color, 1.7f); rr(8, 7.5f, 19.5f, 21, 1.5f); poly(false, 5, 16.5f, 5, 3.5f, 15.5f, 3.5f);
                break;
            case MOVE:
                line(color, 1.7f); poly(false, 11, 4, 4, 4, 4, 20, 11, 20);
                c.drawLine(9, 12, 20.5f, 12, p); poly(false, 16, 7.5f, 20.5f, 12, 16, 16.5f);
                break;
            case DELETE:
                line(color, 1.7f); c.drawLine(4, 6.5f, 20, 6.5f, p); poly(false, 9, 6, 9, 3.5f, 15, 3.5f, 15, 6);
                poly(false, 6, 7, 7, 20.5f, 17, 20.5f, 18, 7); c.drawLine(10.2f, 10.5f, 10.2f, 17, p); c.drawLine(13.8f, 10.5f, 13.8f, 17, p);
                break;
            case RENAME:
                line(color, 1.7f); poly(true, 4, 20, 5, 15.5f, 16, 4.5f, 19.5f, 8, 8.5f, 19); c.drawLine(13.5f, 7, 17, 10.5f, p);
                break;
            case NEWDIR:
                line(color, 1.7f); poly(true, 2.5f, 5, 9, 5, 11, 7.5f, 21.5f, 7.5f, 21.5f, 19.5f, 2.5f, 19.5f);
                c.drawLine(12, 10.5f, 12, 16.5f, p); c.drawLine(9, 13.5f, 15, 13.5f, p);
                break;
            case PACK:
                line(color, 1.7f); rr(3, 4, 21, 9, 1); poly(false, 4.5f, 9, 4.5f, 20.5f, 19.5f, 20.5f, 19.5f, 9); c.drawLine(9.5f, 13, 14.5f, 13, p);
                break;
            case SHARE:
                line(color, 1.6f); c.drawLine(7, 12, 17, 6, p); c.drawLine(7, 12, 17, 18, p);
                fill(color); c.drawCircle(6.5f, 12, 2.7f, p); c.drawCircle(17.5f, 5.5f, 2.7f, p); c.drawCircle(17.5f, 18.5f, 2.7f, p);
                break;
            case SELECT:
                line(color, 1.7f); poly(false, 2.5f, 12.5f, 7, 17, 15.5f, 6.5f); poly(false, 11.5f, 16, 12.5f, 17, 21, 6.5f);
                break;
            case INFO:
                line(color, 1.7f); c.drawCircle(12, 12, 9, p); c.drawLine(12, 11, 12, 16.5f, p); c.drawPoint(12, 7.7f, p);
                break;
            case SWAP:
                line(color, 2f); c.drawLine(4, 8, 19.5f, 8, p); poly(false, 15.5f, 4, 19.5f, 8, 15.5f, 12);
                c.drawLine(4.5f, 16, 20, 16, p); poly(false, 8.5f, 12, 4.5f, 16, 8.5f, 20);
                break;
            case SEARCH:
                line(color, 2f); c.drawCircle(10.5f, 10.5f, 6, p); c.drawLine(15, 15, 20.5f, 20.5f, p);
                break;
            case SORT:
                line(color, 2f); c.drawLine(4, 6.5f, 20, 6.5f, p); c.drawLine(4, 12, 15, 12, p); c.drawLine(4, 17.5f, 10, 17.5f, p);
                break;
            case MORE:
                fill(color); c.drawCircle(12, 5.5f, 1.9f, p); c.drawCircle(12, 12, 1.9f, p); c.drawCircle(12, 18.5f, 1.9f, p);
                break;
            case REFRESH:
                line(color, 2f); c.drawArc(new RectF(5, 5, 19, 19), -20, -290, false, p);
                poly(false, 19.3f, 4.5f, 19, 9.6f, 14, 9.2f);
                break;
            case OPEN:
                line(color, 1.7f); poly(false, 11, 5, 4, 5, 4, 20, 19, 20, 19, 13); c.drawLine(11, 13, 20, 4, p); poly(false, 14.5f, 4, 20, 4, 20, 9.5f);
                break;
            case UPLOAD:
            case DOWNLOAD:
                line(color, 1.8f); c.drawLine(4, 20, 20, 20, p); c.drawLine(12, 4, 12, 16, p);
                if (type == UPLOAD) poly(false, 7, 9, 12, 4, 17, 9); else poly(false, 7, 11, 12, 16, 17, 11);
                break;
            case EYE:
                line(color, 1.7f); path.rewind(); path.moveTo(2, 12); path.quadTo(12, 1, 22, 12); path.quadTo(12, 23, 2, 12); c.drawPath(path, p);
                c.drawCircle(12, 12, 3, p);
                break;
            case CHECK_ON:
                fill(color); rr(3.5f, 3.5f, 20.5f, 20.5f, 2.5f);
                line(0xFF1B1F22, 2.4f); poly(false, 7.5f, 12.3f, 10.8f, 15.6f, 16.8f, 8.8f);
                break;
            case CHECK_OFF:
                line(color, 1.5f); rr(4.2f, 4.2f, 19.8f, 19.8f, 2.5f);
                break;
        }
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
