#!/bin/zsh
# Runs ./gradlew in the current checkout with this machine's JDK, SDK and Cloudflare-aware truststore.
export JAVA_HOME=/Users/tonyh/.asdf/installs/java/temurin-25.0.4+101.0.LTS
export ANDROID_HOME=$HOME/Library/Android/sdk
T=/Users/tonyh/Documents/_project/Tool/pic-edit/.certs/truststore.p12
exec ./gradlew --console=plain -Djavax.net.ssl.trustStore=$T -Djavax.net.ssl.trustStorePassword=changeit -Djavax.net.ssl.trustStoreType=PKCS12 "$@"
