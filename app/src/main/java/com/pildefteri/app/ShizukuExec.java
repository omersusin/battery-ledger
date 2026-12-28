package com.pildefteri.app;

import java.lang.reflect.Method;

import rikka.shizuku.Shizuku;

/**
 * Shizuku 13.1.5 keeps newProcess private. It is only used to run fixed,
 * app-owned shell commands with the shell UID (2000) for this app's own setup.
 */
public final class ShizukuExec {
    private ShizukuExec() {
    }

    public static Process start(String command) throws Exception {
        Method method = Shizuku.class.getDeclaredMethod(
                "newProcess",
                String[].class,
                String[].class,
                String.class
        );
        method.setAccessible(true);
        Object result = method.invoke(
                null,
                new String[]{"/system/bin/sh", "-c", command},
                null,
                null
        );
        return (Process) result;
    }
}
