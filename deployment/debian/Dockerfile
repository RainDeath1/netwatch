FROM debian:bookworm-slim

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        openssh-server \
        iputils-ping \
        nginx \
    && mkdir -p /run/sshd \
    && rm -f /etc/ssh/ssh_host_* \
    && rm -rf /var/lib/apt/lists/*

RUN printf '%s\n' \
    'PermitRootLogin no' \
    'PasswordAuthentication no' \
    'KbdInteractiveAuthentication no' \
    > /etc/ssh/sshd_config.d/netwatch.conf

RUN echo '<h1>NetWatch Debian-01</h1><p>HTTP service is running</p>' \
    > /var/www/html/index.html

EXPOSE 22 80

CMD ["sh", "-c", "ssh-keygen -A && nginx && exec /usr/sbin/sshd -D -e"]