#!/bin/bash
# Build do Ludo em Views/Java puro (UI sem bibliotecas externas;
# ativacao offline usa Vosk+JNA, Apache-2.0, extraidos dos AARs).
# Só android.jar + aapt2 + javac + d8 + zipalign + apksigner.
# Uso: build-views.sh [completo|minimo]
set -e
MODO="${1:-completo}"
export JAVA_HOME=$HOME/workspace/tools/jdk17
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android-sdk
BT=$SDK/build-tools/35.0.0
APP=$HOME/workspace/oppa-agente/android/app/src/main
W=/tmp/ludo-views-$MODO
rm -rf $W; mkdir -p $W/res $W/gen $W/classes $W/dex

if [ "$MODO" = "minimo" ]; then
  SRC=$HOME/workspace/oppa-agente/android/minimo/src/br/com/oppa/MainActivity.java
  SAIDA=$HOME/workspace/ludo-minimo.apk
  VCODE=5; VNAME=0.3.0-minimo
else
  SRC=$APP/java/br/com/oppa/MainActivity.java
  SAIDA=$HOME/workspace/ludo.apk
  VCODE=26; VNAME=0.9.0
fi

# 1) Recursos do app (sem recursos de biblioteca: nao ha biblioteca)
$BT/aapt2 compile --dir $APP/res -o $W/res/app.zip
echo "RES OK"

# 1b) Dependencias da ativacao offline (Vosk Apache-2.0 + JNA Apache-2.0):
# AARs do Maven Central e modelo pt pequeno, em ~/workspace/tools/vosk
# (origens/hashes no RELATORIO.md). Extraidos aqui, nada de Gradle.
VOSK=$HOME/workspace/tools/vosk
mkdir -p $W/vosk-aar $W/jna-aar $W/assets/model-pt
(cd $W/vosk-aar && unzip -q -o $VOSK/vosk-android-0.3.75.aar)
(cd $W/jna-aar && unzip -q -o $VOSK/jna-5.18.1.aar)
unzip -q -o $VOSK/vosk-model-small-pt-0.3.zip -d $W/modelo
cp -r $W/modelo/vosk-model-small-pt-0.3/. $W/assets/model-pt/
rm -f $W/assets/model-pt/README
echo "VOSK OK"; du -sh $W/assets/model-pt

# 2) Link: manifest + recursos + R.java coerentes, do zero
sed 's|<manifest |<manifest package="br.com.oppa" |' $APP/AndroidManifest.xml > $W/AndroidManifest.xml
$BT/aapt2 link \
  -o $W/base.apk \
  -I $SDK/platforms/android-35/android.jar \
  --manifest $W/AndroidManifest.xml \
  --java $W/gen \
  --version-code $VCODE --version-name $VNAME \
  --min-sdk-version 26 --target-sdk-version 35 \
  -A $W/assets -A $APP/assets \
  $W/res/app.zip
echo "LINK OK"
grep -E "ludo_personagem|ic_launcher" $W/gen/br/com/oppa/R.java | head -4
$BT/aapt dump resources $W/base.apk | grep -E "drawable/ludo_personagem:|mipmap/ic_launcher:" | head -2

# 3) Compila R.java + MainActivity.java contra android.jar
FONTES="$SRC"
if [ "$MODO" != "minimo" ]; then
  FONTES="$FONTES $APP/java/br/com/oppa/LudoAcessibilidadeService.java $APP/java/br/com/oppa/IntentRouter.java $APP/java/br/com/oppa/VoiceStateMachine.java $APP/java/br/com/oppa/AutonomyOrchestrator.java"
fi
javac -encoding UTF-8 -source 17 -target 17 -cp $SDK/platforms/android-35/android.jar:$W/vosk-aar/classes.jar:$W/jna-aar/classes.jar \
  -d $W/classes $W/gen/br/com/oppa/R.java $FONTES
echo "JAVAC OK"; ls $W/classes/br/com/oppa/

# 4) Dex: somente as classes do app
cd $W/classes && jar cf $W/app-classes.jar . && cd /
$BT/d8 --release --min-api 26 --lib $SDK/platforms/android-35/android.jar \
  --output $W/dex $W/app-classes.jar $W/vosk-aar/classes.jar $W/jna-aar/classes.jar
echo "D8 OK"; ls -la $W/dex

# 5) Monta, alinha e assina
cp $W/base.apk $W/unsigned.apk
cd $W/dex && zip -q $W/unsigned.apk classes*.dex && cd /
# Bibliotecas nativas (arm64 + arm32; sem x86 p/ nao inflar o APK)
mkdir -p $W/lib/arm64-v8a $W/lib/armeabi-v7a
cp $W/vosk-aar/jni/arm64-v8a/libvosk.so $W/jna-aar/jni/arm64-v8a/libjnidispatch.so $W/lib/arm64-v8a/
cp $W/vosk-aar/jni/armeabi-v7a/libvosk.so $W/jna-aar/jni/armeabi-v7a/libjnidispatch.so $W/lib/armeabi-v7a/
cd $W && zip -q -r $W/unsigned.apk lib && cd /
$BT/zipalign -f -p 4 $W/unsigned.apk $W/aligned.apk
$BT/apksigner sign --ks $HOME/workspace/tools/oppa-debug.keystore --ks-pass pass:<SENHA_DA_SUA_KEYSTORE> \
  --key-pass pass:<SENHA_DA_SUA_KEYSTORE> --out "$SAIDA" $W/aligned.apk
$BT/apksigner verify --verbose "$SAIDA" | head -6
$BT/aapt dump badging "$SAIDA" | head -6
unzip -l "$SAIDA"
ls -la "$SAIDA"; sha256sum "$SAIDA"
