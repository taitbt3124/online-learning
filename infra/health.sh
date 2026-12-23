#!/usr/bin/env bash
exec 3<>/dev/tcp/localhost/8080 || exit 1
printf 'GET /actuator/health HTTP/1.0\r\nHost: localhost\r\n\r\n' >&3
read -r status <&3
[[ $status == *" 200 "* ]]
