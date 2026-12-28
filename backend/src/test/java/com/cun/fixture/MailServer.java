package com.cun.fixture;

import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

/** A small SMTP server that keeps every email and can behave badly. Nothing leaves this computer. */
public final class MailServer implements AutoCloseable {

    public enum Behaviour {
        NORMAL,
        /** Accepts the connection and never says anything. */
        SILENT,
        /** Refuses the recipient and repeats the address, as real servers do. */
        REFUSING,
        /** Takes the email, but reports an error that quotes the recipient. */
        FAILING_AT_THE_END
    }

    public record Email(String recipient, String sender, String subject, String text) {}

    private final ServerSocket server;
    private final List<Email> emails = new CopyOnWriteArrayList<>();
    private final List<Socket> connections = new CopyOnWriteArrayList<>();
    private volatile Behaviour behaviour = Behaviour.NORMAL;
    private volatile CountDownLatch open = new CountDownLatch(0);

    public MailServer() throws IOException {
        server = new ServerSocket(0, 200, InetAddress.getLoopbackAddress());
        Thread.ofPlatform().daemon().start(this::acceptAll);
    }

    public int port() {
        return server.getLocalPort();
    }

    public void behave(Behaviour behaviour) {
        this.behaviour = behaviour;
    }

    /** Accepts connections, but says nothing until {@link #release}. Then it behaves as set. */
    public void hold() {
        open = new CountDownLatch(1);
    }

    public void release() {
        open.countDown();
    }

    /** Normal again, without emails. Ends connections that are waiting. */
    public void reset() {
        behaviour = Behaviour.NORMAL;
        release();
        connections.forEach(MailServer::close);
        connections.clear();
        emails.clear();
    }

    public List<Email> emails() {
        return emails;
    }

    public int connections() {
        return connections.size();
    }

    /** Waits until there are at least so many emails, and returns the last. */
    public Email await(int count) throws InterruptedException {
        var end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (emails.size() < count && System.nanoTime() < end) {
            Thread.sleep(10);
        }
        if (emails.size() < count) {
            throw new AssertionError("Only " + emails.size() + " emails instead of " + count);
        }
        return emails.getLast();
    }

    @Override
    public void close() throws IOException {
        server.close();
        connections.forEach(MailServer::close);
    }

    private static void close(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // It is over either way.
        }
    }

    private void acceptAll() {
        while (!server.isClosed()) {
            try {
                var socket = server.accept();
                connections.add(socket);
                Thread.ofVirtual().start(() -> talk(socket));
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void talk(Socket socket) {
        try (socket;
                var in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1))) {
            if (behaviour == Behaviour.SILENT) {
                in.readLine();
                return;
            }
            open.await();
            say(socket, "220 test");
            var recipient = "";
            Email complete = null;
            for (var line = in.readLine(); line != null; line = in.readLine()) {
                var command = line.toUpperCase();
                if (command.startsWith("EHLO") || command.startsWith("HELO")) {
                    say(socket, "250 test");
                } else if (command.startsWith("RCPT")) {
                    recipient = line.replaceAll("(?i)^RCPT TO:<(.*)>.*", "$1");
                    say(
                            socket,
                            behaviour == Behaviour.REFUSING ? "550 no mailbox <" + recipient + ">" : "250 accepted");
                } else if (command.equals("DATA")) {
                    say(socket, "354 go on");
                    var content = new StringBuilder();
                    for (var part = in.readLine(); part != null && !part.equals("."); part = in.readLine()) {
                        content.append(part.startsWith(".") ? part.substring(1) : part)
                                .append("\r\n");
                    }
                    if (behaviour == Behaviour.FAILING_AT_THE_END) {
                        say(socket, "554 not delivered to <" + recipient + ">");
                    } else {
                        complete = read(recipient, content.toString());
                        say(socket, "250 stored");
                    }
                } else if (command.equals("QUIT")) {
                    // Only now, when the client has nothing more to do. Otherwise the next test could cut its
                    // connection.
                    if (complete != null) {
                        emails.add(complete);
                    }
                    say(socket, "221 bye");
                    return;
                } else {
                    say(socket, "250 ok");
                }
            }
        } catch (IOException | MessagingException | InterruptedException broken) {
            // The client sees the closed connection.
        }
    }

    private static Email read(String recipient, String content) throws MessagingException, IOException {
        var message = new MimeMessage(
                Session.getInstance(new Properties()),
                new ByteArrayInputStream(content.getBytes(StandardCharsets.ISO_8859_1)));
        return new Email(
                recipient,
                message.getFrom()[0].toString(),
                message.getSubject(),
                message.getContent().toString().replace("\r\n", "\n"));
    }

    private static void say(Socket socket, String line) throws IOException {
        socket.getOutputStream().write((line + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
        socket.getOutputStream().flush();
    }
}
