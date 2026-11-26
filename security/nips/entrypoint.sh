#!/usr/bin/env bash

set -Eeuo pipefail

readonly FORWARD_HOST="${FORWARD_HOST:-waf}"
readonly FORWARD_HTTP_PORT="${FORWARD_HTTP_PORT:-8080}"
readonly FORWARD_HTTPS_PORT="${FORWARD_HTTPS_PORT:-8443}"
readonly NFQUEUE_NUM="${NFQUEUE_NUM:-1}"
readonly TRANSIT_INTERFACE="${TRANSIT_INTERFACE:-eth0}"
readonly DNS_RETRIES="${DNS_RETRIES:-60}"

require_number() {
    local name="$1"
    local value="$2"

    if [[ ! "$value" =~ ^[0-9]+$ ]]; then
        echo "$name must be numeric" >&2
        exit 1
    fi
}

require_number "FORWARD_HTTP_PORT" "$FORWARD_HTTP_PORT"
require_number "FORWARD_HTTPS_PORT" "$FORWARD_HTTPS_PORT"
require_number "NFQUEUE_NUM" "$NFQUEUE_NUM"
require_number "DNS_RETRIES" "$DNS_RETRIES"

if ! command -v iptables >/dev/null; then
    echo "iptables is required for inline forwarding" >&2
    exit 1
fi

if ! suricata --build-info | grep -E 'NFQueue support:[[:space:]]+yes' >/dev/null; then
    echo "Suricata was built without NFQUEUE support" >&2
    exit 1
fi

waf_address=""
for ((attempt = 1; attempt <= DNS_RETRIES; attempt++)); do
    waf_address="$(getent ahostsv4 "$FORWARD_HOST" | awk '$2 == "STREAM" { print $1; exit }')"
    if [[ -n "$waf_address" ]]; then
        break
    fi

    echo "Waiting for DNS resolution of $FORWARD_HOST ($attempt/$DNS_RETRIES)"
    sleep 1
done

if [[ -z "$waf_address" ]]; then
    echo "Could not resolve WAF service $FORWARD_HOST" >&2
    exit 1
fi

if [[ "$(sysctl -n net.ipv4.ip_forward)" != "1" ]]; then
    sysctl -w net.ipv4.ip_forward=1 >/dev/null
fi

iptables_command=(iptables --wait 5)

ensure_rule() {
    local table="$1"
    local chain="$2"
    shift 2

    if ! "${iptables_command[@]}" -t "$table" -C "$chain" "$@" 2>/dev/null; then
        "${iptables_command[@]}" -t "$table" -A "$chain" "$@"
    fi
}

install_port_rules() {
    local port="$1"

    ensure_rule nat PREROUTING \
        -i "$TRANSIT_INTERFACE" -p tcp --dport "$port" \
        -j DNAT --to-destination "${waf_address}:${port}"
    ensure_rule nat POSTROUTING \
        -o "$TRANSIT_INTERFACE" -p tcp -d "$waf_address" --dport "$port" \
        -j MASQUERADE

    ensure_rule filter FORWARD \
        -i "$TRANSIT_INTERFACE" -o "$TRANSIT_INTERFACE" \
        -p tcp -d "$waf_address" --dport "$port" \
        -m conntrack --ctstate NEW,ESTABLISHED \
        -j NFQUEUE --queue-num "$NFQUEUE_NUM"
    ensure_rule filter FORWARD \
        -i "$TRANSIT_INTERFACE" -o "$TRANSIT_INTERFACE" \
        -p tcp -d "$waf_address" --dport "$port" \
        -m conntrack --ctstate NEW,ESTABLISHED \
        -j ACCEPT

    ensure_rule filter FORWARD \
        -i "$TRANSIT_INTERFACE" -o "$TRANSIT_INTERFACE" \
        -p tcp -s "$waf_address" --sport "$port" \
        -m conntrack --ctstate ESTABLISHED \
        -j NFQUEUE --queue-num "$NFQUEUE_NUM"
    ensure_rule filter FORWARD \
        -i "$TRANSIT_INTERFACE" -o "$TRANSIT_INTERFACE" \
        -p tcp -s "$waf_address" --sport "$port" \
        -m conntrack --ctstate ESTABLISHED \
        -j ACCEPT
}

"${iptables_command[@]}" -P FORWARD DROP
install_port_rules "$FORWARD_HTTP_PORT"
install_port_rules "$FORWARD_HTTPS_PORT"

echo "Resolved WAF service $FORWARD_HOST to $waf_address"
echo "NFQUEUE $NFQUEUE_NUM is fail-closed (queue bypass is disabled)"
echo "Installed IPv4 NAT rules:"
"${iptables_command[@]}" -t nat -S PREROUTING
"${iptables_command[@]}" -t nat -S POSTROUTING
echo "Installed IPv4 forwarding rules:"
"${iptables_command[@]}" -S FORWARD

exec suricata \
    -q "$NFQUEUE_NUM" \
    -c /opt/suricata/suricata.yaml
