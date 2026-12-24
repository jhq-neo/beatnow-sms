package com.jhq.smsmonitor;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/** Same-signature planner apps can read the active alarm flag. */
public final class AlarmStatusProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sortOrder) {
        if (!"/active".equals(uri.getPath())) throw new IllegalArgumentException("Unknown status URI");
        MatrixCursor result = new MatrixCursor(new String[]{"active"}, 1);
        result.addRow(new Object[]{ParkingStatus.isAlarming(getContext()) ? 1 : 0});
        return result;
    }

    @Override public String getType(Uri uri) { return "vnd.android.cursor.item/vnd.jhq.alarm-status"; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
