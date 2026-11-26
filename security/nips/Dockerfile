FROM jasonish/suricata:7.0

USER root

RUN dnf install -y iptables \
    && dnf clean all \
    && rm -rf /var/cache/dnf \
    && command -v iptables >/dev/null \
    && suricata --build-info | grep -E 'NFQueue support:[[:space:]]+yes' >/dev/null

RUN install -d -m 0755 /opt/suricata/rules
COPY suricata.yaml /opt/suricata/suricata.yaml
COPY local.rules /opt/suricata/rules/local.rules
COPY --chmod=0755 entrypoint.sh /usr/local/bin/nips-entrypoint.sh

ENTRYPOINT ["/usr/local/bin/nips-entrypoint.sh"]
