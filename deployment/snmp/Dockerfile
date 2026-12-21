FROM debian:bookworm-slim
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends snmp snmpd \
    && rm -rf /var/lib/apt/lists/*
COPY start.sh /usr/local/bin/start-agent
RUN sed -i 's/\r$//' /usr/local/bin/start-agent && chmod 755 /usr/local/bin/start-agent
EXPOSE 161/udp
ENTRYPOINT ["/usr/local/bin/start-agent"]
