package com.gberguy.ecpatches.core;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class PatchPolicySession {
    private Object connection;
    private PatchSettings settings;
    private boolean expected;
    private final Set<Object> retired = Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());

    public synchronized void observe(Object connection, boolean supported) {
        if (connection == null) throw new IllegalArgumentException("Missing connection");
        if (retired.contains(connection)) return;
        if (this.connection != connection) {
            if (this.connection != null) retired.add(this.connection);
            this.connection = connection;
            settings = null;
            expected = supported;
        } else if (supported) expected = true;
    }

    public synchronized boolean accept(Object connection, PatchSettings settings) {
        if (this.connection != connection || !expected) return false;
        if (settings == null || this.settings != null) throw new IllegalArgumentException("Missing or duplicate ECT policy");
        this.settings = settings;
        return true;
    }

    public synchronized void end(Object connection) {
        if (connection != null) retired.add(connection);
        if (this.connection == connection) {
            this.connection = null;
            settings = null;
            expected = false;
        }
    }

    public synchronized boolean waiting(Object connection) { return this.connection == connection && expected && settings == null; }
    public synchronized boolean received(Object connection) { return this.connection == connection && settings != null; }
    public synchronized PatchSettings settings(PatchSettings local, boolean client) {
        if (!client || connection == null) return local;
        return PatchSettings.clientPolicy(local, settings == null ? PatchSettings.original() : settings);
    }
}
