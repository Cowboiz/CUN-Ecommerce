package com.cun.ecommerce.identity.internal.application;

import java.io.Console;

/** What {@link FirstAdminCommand} needs from a terminal. An interface, because a test has none. */
interface Terminal {

    void say(String text);

    /** Null when the operator closes the input. */
    String ask(String question);

    /** Without showing what is typed. */
    String askHidden(String question);

    static Terminal of(Console console) {
        return new Terminal() {
            @Override
            public void say(String text) {
                console.printf("%s%n", text);
            }

            @Override
            public String ask(String question) {
                return console.readLine("%s: ", question);
            }

            @Override
            public String askHidden(String question) {
                var typed = console.readPassword("%s: ", question);
                return typed == null ? null : new String(typed);
            }
        };
    }
}
