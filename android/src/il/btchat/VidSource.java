package il.btchat;

import android.media.MediaDataSource;

/** מקור לנגן הווידאו של אנדרואיד (אנדרואיד 6 ומעלה): קורא מהסרטון תוך כדי שהוא מגיע מהמחשב. */
final class VidSource extends MediaDataSource {
    private final Vid.Entry e;
    /** הנגן נסגר: קריאה שמחכה לחלק מהמחשב חוזרת מיד (אחרת סגירת הנגן הייתה נתקעת). */
    volatile boolean cancelled;

    VidSource(Vid.Entry e) { this.e = e; }

    @Override
    public int readAt(long position, byte[] buffer, int offset, int size) {
        return Vid.readAt(e, this, position, buffer, offset, size);
    }

    @Override
    public long getSize() {
        synchronized (e) { return e.size; }
    }

    @Override
    public void close() { }
}
