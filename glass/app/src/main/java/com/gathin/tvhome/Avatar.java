package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Cozy's picture, sent from the phone page and kept in the app's private storage. */
final class Avatar {
    /** Set by whoever shows the picture, to redraw it when a new one arrives. */
    static volatile Runnable changed;

    private static File file(Context c) {
        return new File(c.getFilesDir(), "avatar.png");
    }

    static Bitmap load(Context c) {
        return file(c).exists() ? BitmapFactory.decodeFile(file(c).getPath()) : null;
    }

    static String save(Context c, byte[] picture) {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, size);
        if (size.outWidth < 1 || size.outWidth > 1024 || size.outHeight > 1024) return "That is not a usable picture.";
        File part = new File(c.getFilesDir(), "avatar.part");
        try (OutputStream out = new FileOutputStream(part)) {
            out.write(picture);
        } catch (IOException e) {
            return "The TV could not save it.";
        }
        if (!part.renameTo(file(c))) return "The TV could not save it.";
        Runnable redraw = changed;
        if (redraw != null) redraw.run();
        return "Done. Look at the top right of your TV.";
    }
}
