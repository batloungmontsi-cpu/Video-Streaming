package com.example.firstassigment.util;

import java.util.prefs.Preferences;

/**
 * Remembers the demo sign-in between runs using the JDK {@link Preferences}
 * store. This is deliberately only a demo session: there are no real accounts
 * or passwords, just the display name of the current viewer.
 *
 * <p>Keeping this in its own utility class means the view never touches the
 * preferences API directly; it only asks "who is signed in?" and updates its
 * profile chip accordingly.</p>
 */
public final class UserSessionStore {
    private static final String USER_KEY = "signed-in-user";
    private final Preferences preferences = Preferences.userNodeForPackage(UserSessionStore.class);

    /**
     * Returns the signed-in display name, or {@code null} when signed out.
     * A blank stored value is treated as "signed out" so old saves cannot show
     * an empty profile chip.
     */
    public String currentUser() {
        String stored = preferences.get(USER_KEY, "");
        return stored.isBlank() ? null : stored;
    }

    /** Convenience wrapper used by the view to choose sign-in vs account panel. */
    public boolean isSignedIn() {
        return currentUser() != null;
    }

    /**
     * Stores the display name after a successful demo sign-in. The email part
     * is stripped by the view; here we only trim stray whitespace.
     */
    public void signIn(String displayName) {
        preferences.put(USER_KEY, displayName.trim());
    }

    /** Clears the demo session so the profile chip returns to "SIGN IN". */
    public void signOut() {
        preferences.remove(USER_KEY);
    }
}
