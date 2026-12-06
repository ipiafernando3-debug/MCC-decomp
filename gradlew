#!/bin/sh

set -e

DIR=$(dirname "$0")
APP_HOME="$DIR"
APP_NAME="Gradle"
APP_BASE_NAME=$(basename "$0")

DEFAULT_JVM_OPTS='"-Xmx2048m" "-Dfile.encoding=UTF-8"'

os_is_cygwin=false
os_is_msys=false
os_is_darwin=false
os_is_mingw=false
case "$(uname)" in
  CYGWIN* ) os_is_cygwin=true;;
  Darwin* ) os_is_darwin=true;;
  MINGW* ) os_is_mingw=true;;
  MSYS* ) os_is_msys=true;;
esac

CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ -n "$JAVA_HOME" ] ; then
  case "$(uname)" in
    CYGWIN* )
      JAVA_HOME=$(cygpath --path --mixed "$JAVA_HOME")
      CLASSPATH=$(cygpath --path --mixed "$CLASSPATH")
      ;;
  esac
  if [ -x "$JAVA_HOME/jre/sh/java" ] ; then
    JAVACMD="$JAVA_HOME/jre/sh/java"
  else
    JAVACMD="$JAVA_HOME/bin/java"
  fi
else
  JAVACMD="java"
fi

if [ ! -x "$JAVACMD" ] ; then
  echo "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH." >&2
  exit 1
fi

exec "$JAVACMD" $DEFAULT_JVM_OPTS -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
