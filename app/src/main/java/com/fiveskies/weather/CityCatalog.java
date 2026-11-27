package com.fiveskies.weather;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class CityCatalog {
    private static final String ASSET = "indian_places.db";
    private static final String FIELDS = "p.name, p.state, p.district, p.lat, p.lon, p.id";

    static List<Weather.City> search(Context context, String query) throws IOException {
        File file = catalogFile(context);
        List<Weather.City> results = new ArrayList<>();
        String term = Normalizer.normalize(query.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "");
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(file.getPath(), null, SQLiteDatabase.OPEN_READONLY)) {
            if (term.isEmpty()) {
                read(database, "SELECT " + FIELDS + " FROM places p ORDER BY p.population DESC, p.name LIMIT 20",
                    null, results);
            } else if (term.length() >= 2) {
                read(database, "SELECT " + FIELDS + " FROM names n JOIN places p ON p.id=n.id "
                    + "WHERE n.term>=? AND n.term<? GROUP BY p.id "
                    + "ORDER BY MAX(n.term=?) DESC, p.population DESC, p.name, p.state, p.district LIMIT 60",
                    new String[]{term, term + "\uFFFF", term}, results);
            }
        }
        return results;
    }

    static Weather.City nearest(Context context, double latitude, double longitude) throws IOException {
        List<Weather.City> places = new ArrayList<>();
        try (SQLiteDatabase database = SQLiteDatabase.openDatabase(catalogFile(context).getPath(),
                null, SQLiteDatabase.OPEN_READONLY)) {
            String lat = Double.toString(latitude);
            String lon = Double.toString(longitude);
            String cosine = Double.toString(Math.pow(Math.cos(Math.toRadians(latitude)), 2));
            read(database, "SELECT " + FIELDS + " FROM places p "
                + "WHERE p.lat BETWEEN ? AND ? AND p.lon BETWEEN ? AND ? "
                + "ORDER BY (p.lat-?)*(p.lat-?) + ?*(p.lon-?)*(p.lon-?) LIMIT 1",
                new String[]{Double.toString(latitude - .15), Double.toString(latitude + .15),
                    Double.toString(longitude - .15), Double.toString(longitude + .15),
                    lat, lat, cosine, lon, lon}, places);
        }
        return places.isEmpty() ? null : places.get(0);
    }

    private static File catalogFile(Context context) throws IOException {
        File file = new File(context.getNoBackupFilesDir(), "india-places-v1.db");
        synchronized (CityCatalog.class) {
            if (!file.isFile()) install(context, file);
        }
        return file;
    }

    private static void read(SQLiteDatabase database, String sql, String[] arguments, List<Weather.City> results) {
        try (Cursor cursor = database.rawQuery(sql, arguments)) {
            while (cursor.moveToNext()) {
                results.add(new Weather.City(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getDouble(3), cursor.getDouble(4), cursor.getInt(5)));
            }
        }
    }

    private static void install(Context context, File destination) throws IOException {
        File temp = File.createTempFile("city-catalog", ".tmp", destination.getParentFile());
        try {
            try (InputStream input = context.getAssets().open(ASSET);
                 FileOutputStream output = new FileOutputStream(temp)) {
                byte[] buffer = new byte[32768];
                int bytes;
                while ((bytes = input.read(buffer)) != -1) output.write(buffer, 0, bytes);
            }
            if (!temp.renameTo(destination)) throw new IOException("Unable to install the city directory");
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    private CityCatalog() {}
}
