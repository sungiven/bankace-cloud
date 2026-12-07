# run-local.sh / run-monolith.sh 共用的函数（只供 source，不单独执行）。
# 调用方须先设置 LOGS（PID 文件目录）。

# 需要 JDK 21+：当前 JAVA_HOME（未设则看 PATH 上的 java）低于 21 时，若有 sdkman 的 21 则切过去，否则报错退出。
# （sg docker -c 起的新 shell 常带系统默认 JAVA_HOME，可能是 17）
SDK_JAVA21="$HOME/.sdkman/candidates/java/21.0.13.1.2-amzn"
java_major() {  # $1 = java 可执行文件；输出主版本号，取不到输出 0
  local v
  v=$("$1" -version 2>&1 | awk -F'"' '/version/ {print $2; exit}') || true
  v=${v#1.}            # 1.8.0_x → 8.0_x
  v=${v%%[.+_-]*}      # 21.0.13 → 21
  [[ "$v" =~ ^[0-9]+$ ]] && echo "$v" || echo 0
}
ensure_jdk21() {  # 不满足时 exit 1；满足时导出 JAVA_HOME / PATH
  local current_java current_major=0
  if [[ -n "${JAVA_HOME:-}" ]]; then
    current_java="$JAVA_HOME/bin/java"
  else
    current_java="$(command -v java || true)"
  fi
  if [[ -n "$current_java" && -x "$current_java" ]]; then
    current_major=$(java_major "$current_java")
  fi
  if (( current_major < 21 )); then
    if [[ -x "$SDK_JAVA21/bin/java" ]]; then
      echo "==> JDK ${current_major} < 21（${current_java:-未找到 java}），切换到 $SDK_JAVA21"
      export JAVA_HOME="$SDK_JAVA21"
    else
      echo "需要 JDK 21+，当前为 ${current_major}（${current_java:-未找到 java}）；请设置 JAVA_HOME 指向 JDK 21" >&2
      exit 1
    fi
  fi
  if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
}

health_up() { curl -sf --max-time 3 "http://localhost:$1/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; }
port_busy() { ss -ltn "sport = :$1" 2>/dev/null | grep -q LISTEN; }
# $1 = 服务名：logs/<name>.pid 存在且进程存活
pid_alive() { [[ -f "$LOGS/$1.pid" ]] && kill -0 "$(cat "$LOGS/$1.pid")" 2>/dev/null; }
