#!/usr/bin/env bash
# jdk21-env.sh — JDK21 定位单源 (被 check-java / check-integration / testenv-deploy source)
# PATH 上的 java 与 Maven 实际用的 JDK 可能不是同一个 (Homebrew mvn 自带最新 openjdk, 升到 27
# 后 Lombok 编译即炸 ExceptionInInitializerError: EndPosTable); 两处都判 21, 切不到就报错退出。

jdk21_major() { "$1" -version 2>&1 | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -1; }

if [ "$(jdk21_major java)" != "21" ] \
  || [ "$(mvn -v 2>/dev/null | sed -n 's/^Java version: \([0-9][0-9]*\).*/\1/p')" != "21" ]; then
  BREW_JDK="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
  if [ -x "$BREW_JDK/bin/java" ]; then
    export JAVA_HOME="$BREW_JDK"
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
fi

MVN_JDK="$(mvn -v 2>/dev/null | sed -n 's/^Java version: \([0-9][0-9]*\).*/\1/p')"
if [ "$MVN_JDK" != "21" ]; then
  echo "❌ 门禁必须 JDK21: Maven 当前 JDK=${MVN_JDK:-未知} (mvn -v), 且未找到 /opt/homebrew/opt/openjdk@21; 装 brew openjdk@21 或把 JAVA_HOME 指到 JDK21" >&2
  exit 1
fi
