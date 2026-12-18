# One Touch AI

One Touch AI permite elegir qué app abre Android al recibir el comando de voz de LibrePods. Está pensado para usar la pulsación larga de los AirPods con un Galaxy S25 Ultra.

## Instalar y configurar

1. Instala `OneTouchAI.apk` desde [Releases](../../releases) y abre One Touch AI.
2. En **Elegir destino**, selecciona una entrada de **Asistente** o **Comando de voz** si tu app la ofrece. **Abrir app** inicia su pantalla normal. Usa **Probar destino** para comprobar la entrada.
3. En LibrePods, asigna **Asistente digital** a la pulsación larga del auricular que prefieras.
4. En One Touch AI, pulsa **Abrir selector de voz**. Si Android muestra un selector, elige **One Touch AI** y toca **Siempre** si está disponible. Si abre la app anterior directamente, abre **Ayuda de conexión** para acceder a sus ajustes y borrar su preferencia de apertura.
5. Con el teléfono desbloqueado, mantén pulsado el AirPod. Puedes cambiar el destino en One Touch AI en cualquier momento.

**Usar como asistente de Android** abre los ajustes desde los que puedes asignar a One Touch AI los gestos de asistente del sistema. Android resuelve `ACTION_VOICE_COMMAND` y el rol de asistente por separado. La disponibilidad de **Siempre**, la apertura desde segundo plano y el comportamiento con la pantalla bloqueada dependen de la versión de LibrePods y de Android/One UI. Los asistentes que solo ofrecen un servicio de voz propio del sistema pueden aparecer únicamente como **Abrir app**.

## Compilar

Requiere JDK 17 o posterior, Bash, `zip`, Android SDK Platform 35 y Android Build Tools 35.0.0.

```bash
export ANDROID_SDK_ROOT=/ruta/al/android-sdk
./build.sh
```

El APK se genera en `build/OneTouchAI.apk`. La compilación local usa `build/debug.keystore` por defecto. Conserva el almacén original si quieres instalar actualizaciones sobre ese APK. Para firmar con una clave propia, define `PULSAVOZ_KEYSTORE`, `PULSAVOZ_KEY_ALIAS`, `PULSAVOZ_KEYSTORE_PASSWORD` y, si difiere, `PULSAVOZ_KEY_PASSWORD`.

## Integración

LibrePods envía un intent implícito `android.intent.action.VOICE_COMMAND`. One Touch AI registra una actividad para ese intent y para `android.intent.action.ASSIST`. Detecta actividades exportadas en las apps instaladas, guarda el componente elegido y le envía un intent explícito. La app carece de permisos de Bluetooth, micrófono, accesibilidad e Internet.

- [Acción de pulsación larga de LibrePods](https://github.com/kavishdevar/librepods/blob/89356c08cea3db0b6b54792d9329d09a87cc85fa/android/app/src/main/java/me/kavishdevar/librepods/services/AirPodsService.kt#L1201-L1220)
- [AssistMapper](https://github.com/amirzaidi/AssistMapper) y [AnyAssistant](https://github.com/tytydraco/AnyAssistant) como referencias de integración con el selector de asistente.
