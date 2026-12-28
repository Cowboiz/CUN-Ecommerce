# Catches the email of a local computer. Never for a server: whoever opens its page can use every reset link.
FROM axllent/mailpit:v1.35.1 AS original

# Only the program. Without Alpine there is no shell and nothing else to update; CI scans the result.
FROM scratch
COPY --from=original /mailpit /mailpit
USER 10001:10001
EXPOSE 1025 8025
HEALTHCHECK --interval=30s --timeout=3s --retries=2 --start-period=10s --start-interval=1s CMD ["/mailpit", "readyz"]
ENTRYPOINT ["/mailpit"]
