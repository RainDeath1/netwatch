#!/bin/sh
set -eu
for path in /etc/snmp/snmpd.conf /var/lib/snmp/snmpd.conf; do
    test -s "$path" || { echo "Missing imported file: $path" >&2; exit 1; }
done
# Keep local state private and writable after snmpd drops privileges.
chown -R Debian-snmp:Debian-snmp /var/lib/snmp
chmod 700 /var/lib/snmp
chmod 600 /var/lib/snmp/snmpd.conf
chown root:Debian-snmp /etc/snmp/snmpd.conf
chmod 640 /etc/snmp/snmpd.conf
exec /usr/sbin/snmpd -f -Lo -u Debian-snmp -g Debian-snmp -p /run/snmpd.pid
