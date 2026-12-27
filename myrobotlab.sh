#!/usr/bin/env bash

REPO_FILE=libraries/repo.json

APPDIR="$(dirname -- ${0})"

echo APPDIR=${APPDIR}

CLASSPATH="${CLASSPATH}:${APPDIR}/target/classes/*:${APPDIR}/libraries/jar/*:${APPDIR}/myrobotlab.jar"
export CLASSPATH

echo CLASSPATH=${CLASSPATH}

# TODO move vars to top
# TODO have --id as an optional var

# TODO - option to package jdk for now use bin in path
JAVA=java
# if we decide to package the jvm
if [ -x "${APPDIR}/java/bin/java" ]; then
  JAVA=${APPDIR}/java/bin/java
elif ! command -v java >/dev/null 2>&1; then
  if [[ -n "$JAVA_HOME" ]] && [[ -x "$JAVA_HOME/bin/java" ]]; then
    echo found java executable in JAVA_HOME
    JAVA="$JAVA_HOME/bin/java"
  else
    echo "Java was not found. MyRobotLab requires Java 17.0.20+, 21.0.12+ or 25+."
    echo "For example: sudo apt install openjdk-17-jdk"
    exit 1
  fi
fi

# ---------------------------------------------------------------------------
# Java version check.
#
# OpenCV 4.13 (JavaCV 1.5.13) is built with Visual Studio 2022. On Windows the
# JDK's own msvcp140.dll / vcruntime140.dll always take priority, so the JDK
# build decides whether OpenCV loads; older builds fail with
#   UnsatisfiedLinkError: jniopencv_core.dll: Can't find dependent libraries
# The same rule is applied on every platform so one Java works everywhere.
#
# Supported: Java 17.0.20+, Java 21.0.12+, Java 25 or newer.
# Rejected:  below 17, 17.0.19 and older, 21.0.11 and older, and the
#            end-of-life feature releases 18, 19, 20, 22, 23, 24.
# ---------------------------------------------------------------------------
JAVA_SPEC=$("$JAVA" -version 2>&1 | head -1 | cut -d'"' -f2 | sed '/^1\./s///')
JAVA_MAJOR=$(printf '%s' "$JAVA_SPEC" | cut -d'.' -f1 | cut -d'-' -f1 | cut -d'+' -f1)
JAVA_UPDATE=$(printf '%s' "$JAVA_SPEC" | cut -d'.' -f3 | cut -d'_' -f1 | cut -d'+' -f1 | cut -d'-' -f1)
if [ -z "$JAVA_UPDATE" ]; then
  JAVA_UPDATE=0
fi
JAVA_UPDATE=$((10#$JAVA_UPDATE))

JAVA_BAD=""
if [ "$JAVA_MAJOR" -lt 17 ]; then
  JAVA_BAD="Java ${JAVA_MAJOR} is older than Java 17."
elif [ "$JAVA_MAJOR" -eq 17 ] && [ "$JAVA_UPDATE" -lt 20 ]; then
  JAVA_BAD="Java 17 builds before 17.0.20 ship a Visual C++ runtime that is too old for OpenCV."
elif [ "$JAVA_MAJOR" -eq 21 ] && [ "$JAVA_UPDATE" -lt 12 ]; then
  JAVA_BAD="Java 21 builds before 21.0.12 ship a Visual C++ runtime that is too old for OpenCV."
elif [ "$JAVA_MAJOR" -ge 18 ] && [ "$JAVA_MAJOR" -le 20 ]; then
  JAVA_BAD="Java ${JAVA_MAJOR} is end-of-life and was built with a Visual C++ runtime that is too old for OpenCV."
elif [ "$JAVA_MAJOR" -ge 22 ] && [ "$JAVA_MAJOR" -le 24 ]; then
  JAVA_BAD="Java ${JAVA_MAJOR} is end-of-life and may have been built with a Visual C++ runtime that is too old for OpenCV."
fi

if [ -n "$JAVA_BAD" ]; then
  echo "Your Java version (${JAVA_SPEC}) is not supported."
  echo "$JAVA_BAD"
  echo "Starting OpenCV with it fails with: UnsatisfiedLinkError: jniopencv_core.dll: Can't find dependent libraries."
  echo "MyRobotLab requires Java 17.0.20+, Java 21.0.12+ or Java 25 or newer. Install one of those and run MyRobotLab with it."
  exit 1
fi
echo "found java ${JAVA_SPEC}"


# Processing/Arduino handle this in an array - no need for now
JAVA_OPTIONS="-Djava.library.path=libraries/native -Djna.library.path=libraries/native -Dfile.encoding=UTF-8"

if (( $# > 0 )); 
then
  echo "USER SUPPLIED ARGS"
  "${JAVA}" ${JAVA_OPTIONS} -cp ${CLASSPATH} org.myrobotlab.service.Runtime $@
  exit
fi

# IS THIS VALID 2>&1 IF ALREADY GOING TO A LOG FILE - CYBER SAID SOME LOGGING WAS MISSING

if test -f "$REPO_FILE"; then
    echo "$REPO_FILE exists."
else 
    echo "$REPO_FILE does not exist."
    "${JAVA}" ${JAVA_OPTIONS} -cp ${CLASSPATH} org.myrobotlab.service.Runtime --install
fi

"${JAVA}" ${JAVA_OPTIONS} -cp ${CLASSPATH} org.myrobotlab.service.Runtime --log-level info -s log Log security Security webgui WebGui intro Intro python Python

echo $# $@