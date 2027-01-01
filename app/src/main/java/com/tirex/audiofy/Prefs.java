package com.tirex.audiofy;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** SharedPreferences wrapper for AudioFy settings and favourites. */
public final class Prefs {
    private static final String FILE = "audiofy";

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // --- sound / HRA
    public boolean hra() { return sp.getBoolean("hra", true); }
    public void setHra(boolean v) { sp.edit().putBoolean("hra", v).apply(); }

    public boolean crossfeed() { return sp.getBoolean("crossfeed", false); }
    public void setCrossfeed(boolean v) { sp.edit().putBoolean("crossfeed", v).apply(); }

    public int crossfeedAmount() { return sp.getInt("cf_amount", 50); }
    public void setCrossfeedAmount(int v) { sp.edit().putInt("cf_amount", v).apply(); }

    public boolean tune432() { return sp.getBoolean("tune432", false); }
    public void setTune432(boolean v) { sp.edit().putBoolean("tune432", v).apply(); }

    public float volume() { return sp.getFloat("volume", 1f); }
    public void setVolume(float v) { sp.edit().putFloat("volume", Math.max(0f, Math.min(1f, v))).apply(); }

    // --- playback
    public boolean shuffle() { return sp.getBoolean("shuffle", false); }
    public void setShuffle(boolean v) { sp.edit().putBoolean("shuffle", v).apply(); }

    public int repeat() { return sp.getInt("repeat", 0); }
    public void setRepeat(int v) { sp.edit().putInt("repeat", v).apply(); }

    // --- misc
    public boolean permAsked() { return sp.getBoolean("perm_asked", false); }
    public void setPermAsked(boolean v) { sp.edit().putBoolean("perm_asked", v).apply(); }

    public boolean isFavorite(long songId) {
        return sp.getStringSet("favs", Collections.<String>emptySet())
                .contains(String.valueOf(songId));
    }

    public void setFavorite(long songId, boolean on) {
        Set<String> cur = new HashSet<>(
                sp.getStringSet("favs", Collections.<String>emptySet()));
        if (on) cur.add(String.valueOf(songId));
        else cur.remove(String.valueOf(songId));
        sp.edit().putStringSet("favs", cur).apply();
    }
}
