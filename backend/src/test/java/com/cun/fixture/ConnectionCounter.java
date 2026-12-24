package com.cun.fixture;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Stands at the address of the database, counts connections and closes them. No real database can be reached. */
public final class ConnectionCounter implements AutoCloseable {

    private final AtomicInteger connections = new AtomicInteger();
    private final ServerSocket socket;

    public ConnectionCounter() throws IOException {
        socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!socket.isClosed()) {
                try (var connection = socket.accept()) {
                    connections.incrementAndGet();
                } catch (IOException closed) {
                    // The test has ended.
                }
            }
        });
    }

    public int connections() {
        return connections.get();
    }

    /** Starts the application with these variables and the address of this counter. */
    public Throwable startupErrorWith(Map<String, String> variables) {
        var all = new HashMap<>(variables);
        all.put("CUN_DB_HOST", socket.getInetAddress().getHostAddress());
        all.put("CUN_DB_PORT", Integer.toString(socket.getLocalPort()));
        return ApplicationStart.errorWith(all);
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
