package com.cybereun.softschedule;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore.MediaColumns;
import android.provider.MediaStore;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** 문서/Soft Schedule 폴더에 날짜별로 자동 백업한다. 앱을 지워도 파일은 남는다. */
final class Backup {
    private static final int KEEP = 14;
    private static final String DIR = "Documents/Soft Schedule/";

    /** 권한 없이 문서 폴더에 쓸 수 있는 것은 안드로이드 10부터다. */
    static boolean available() { return Build.VERSION.SDK_INT >= 29; }

    @TargetApi(29)
    static synchronized boolean save(Context c, String name, String text) {
        ContentResolver r = c.getContentResolver();
        Uri files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        String tail = name.substring(name.lastIndexOf('-')); // 이 기기의 이름표
        Uri file = null;
        boolean fresh = false;
        try {
            try (Cursor q = r.query(files, new String[]{MediaColumns._ID}, MediaColumns.RELATIVE_PATH + "=? AND " + MediaColumns.DISPLAY_NAME + "=?", new String[]{DIR, name}, null)) {
                if (q != null && q.moveToFirst()) file = ContentUris.withAppendedId(files, q.getLong(0));
            }
            if (file == null) {
                ContentValues v = new ContentValues();
                v.put(MediaColumns.DISPLAY_NAME, name);
                v.put(MediaColumns.MIME_TYPE, "application/json");
                v.put(MediaColumns.RELATIVE_PATH, DIR);
                file = r.insert(files, v);
                fresh = true;
            }
            if (file == null) return false;
            try (OutputStream out = r.openOutputStream(file, "wt")) {
                if (out == null) return false;
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
            try (Cursor q = r.query(files, new String[]{MediaColumns._ID}, MediaColumns.RELATIVE_PATH + "=? AND " + MediaColumns.DISPLAY_NAME + " LIKE ?",
                    new String[]{DIR, "soft-schedule-auto-%" + tail}, MediaColumns.DISPLAY_NAME + " DESC")) {
                for (int i = 0; q != null && q.moveToNext(); i++) if (i >= KEEP) r.delete(ContentUris.withAppendedId(files, q.getLong(0)), null, null);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            if (fresh && file != null) try { r.delete(file, null, null); } catch (RuntimeException ignored) { }
            return false;
        }
    }
}
