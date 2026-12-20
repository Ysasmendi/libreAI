# LibreAI

[English guide](README.en.md)

Elige qué abrir al mantener pulsado un AirPod con [LibrePods](https://github.com/librepods-org/librepods). LibreAI 0.2.1 es la actualización bilingüe de One Touch AI. Funciona desde Android 11 y no solicita permisos. Para el gesto integrado revisado en LibrePods se necesita Android 13 o posterior.

- **Automático** abre el destino guardado directamente. Puedes probar otro y volver al anterior sin cambiar el asistente global.
- **Selector** pregunta en cada pulsación. Guarda tus favoritos para ver solo esas entradas y abrirlas con un toque. Sin favoritos verás la lista completa. Puedes buscar por nombre o paquete.

## Idioma

LibreAI sigue la lista de idiomas de Android. Usa el español o el inglés según el orden de preferencia del móvil. Si ninguno está en la lista, usa el inglés.

En Android 13 o posterior puedes cambiar solo el idioma de LibreAI en **Ajustes → Aplicaciones → LibreAI → Idioma**. La ruta puede variar según el fabricante. Elige la opción predeterminada del sistema para volver al modo automático. En Android 11 y 12 se usa el idioma del sistema.

Cambiar el idioma conserva los asistentes, favoritos y el último comando. Los nombres de las apps instaladas, sus interfaces y los diálogos de Android pueden aparecer en otro idioma.

## Instalación

Si ya instalaste LibreAI 0.2.0, actualiza con el mismo tipo de APK y la misma firma para conservar tus preferencias.

La versión normal usa el mismo identificador que One Touch AI, `dev.pulsavoz.bridge`. Android conserva la selección al actualizar con la misma firma. Si ya tienes una instalación con otra firma, puedes usar **LibreAI-Prueba.apk** en paralelo. Esta variante tiene preferencias independientes y su propio registro como receptor de voz. No necesitas desinstalar la anterior para probarla. Evita instalar las dos variantes de LibreAI a la vez porque ambas muestran el mismo nombre.

## Conectar el gesto

1. Abre LibreAI. En **Automático → Elegir destino**, toca una entrada. Con **Probar** puedes verificarla antes de guardar. En **Selector → Elegir favoritos**, marca las entradas que quieras y guarda. El botón triangular de la tarjeta prueba la elección local.
2. En LibrePods asigna **Asistente digital** a la pulsación larga del auricular. Puedes dejar el control de ruido en el otro.
3. En LibreAI pulsa **Probar comando de Android → Continuar**. Si Android pregunta, elige **LibreAI**. **Siempre** también puede afectar a otros accesorios que envíen el mismo comando. Podrás seguir cambiando de asistente desde LibreAI.
4. Con el teléfono desbloqueado y la cámara cerrada, mantén pulsado el AirPod. Repite con LibrePods visible, en segundo plano y con el asistente ya abierto.

**Asistente** y **Comando de voz** solicitan entradas públicas diferentes. Prueba las dos si están disponibles. **Abrir app** pide la pantalla normal. Que se abra una aplicación no garantiza que empiece a escuchar ni que seleccione el micrófono de los AirPods. Las apps que solo exponen un servicio del sistema pueden aparecer únicamente como lanzadores.

## Diagnóstico

| Qué ves | Qué comprobar |
| --- | --- |
| Android apunta a otra app | Abre **Conexión y ajustes → Ajustes de la app actual**. Revisa sus preferencias de apertura y vuelve a probar. Algunos fabricantes no ofrecen el selector. |
| La prueba local funciona pero el auricular no responde | Borra el último comando desde **Conexión y ajustes**, pulsa el AirPod y vuelve a LibreAI sin usar la prueba de Android. Si no aparece ningún comando, comprueba el gesto en LibrePods y las restricciones de segundo plano. |
| **Apertura solicitada** | Android recibió la petición de abrir el destino. Comprueba en la app si se inició la escucha. |
| Pantalla apagada, bloqueada o petición caducada | Desbloquea el teléfono y repite. El puente descarta órdenes sin foco tras cinco segundos para evitar aperturas tardías. |
| El destino desapareció | Elige otra entrada. Una petición fallida no borra el destino guardado. |

Android resuelve el comando de voz y el rol de asistente del sistema por separado. El rol global es opcional. En **Conexión y ajustes → Asistente de Android → Elegir otro destino** puedes elegir un destino independiente para las peticiones `ASSIST`. Por defecto siguen la misma configuración del gesto.

## Alcance y privacidad

[LibrePods envía](https://github.com/librepods-org/librepods/blob/89356c08cea3db0b6b54792d9329d09a87cc85fa/android/app/src/main/java/me/kavishdevar/librepods/services/AirPodsService.kt#L1187-L1222) `ACTION_VOICE_COMMAND` con `FLAG_ACTIVITY_NEW_TASK`. No incluye el lado del auricular ni la hora de la pulsación física. Si se configura el gesto en ambos, comparten la misma selección. Android puede [limitar el inicio de actividades en segundo plano](https://developer.android.com/guide/components/activities/secure-bal). LibreAI empieza a medir el plazo de cinco segundos cuando recibe el comando.

LibreAI comprueba el filtro, la actividad, la exportación y los permisos del componente elegido. Construye un intent explícito nuevo sin propagar datos del emisor. En Automático consulta solo el paquete guardado. En el selector carga las entradas en segundo plano y distingue componentes con nombre idéntico. Para asistencia y voz utiliza `SINGLE_TOP` para que una actividad ya visible pueda recibir otro comando. La app de destino decide cómo procesarlo.

Los destinos y favoritos se guardan en preferencias privadas, excluidas de las copias y transferencias. El diagnóstico guarda solo la acción, la hora y el resultado del último comando recibido. El registro se reemplaza al recibir otro, se descarta al consultarlo pasadas 24 horas y se puede borrar manualmente. Cualquier emisor compatible puede enviar el comando. LibreAI no identifica el dispositivo de origen ni recoge audio, conversaciones o registros de otras apps.

## Compilación

Requiere Bash, JDK 17 o posterior, `zip`, Android SDK Platform 35 y Android Build Tools 35.0.0.

```bash
export ANDROID_SDK_ROOT=/ruta/al/android-sdk
./build.sh
./build.sh --preview
```

- `build/LibreAI.apk` usa la identidad original. Sin configuración de firma emplea `build/debug.keystore`. Guarda ese archivo fuera del repositorio si necesitas actualizar instalaciones de prueba.
- `build/LibreAI-Prueba.apk` usa `dev.pulsavoz.bridge.preview` y la clave local de pruebas. Es independiente de la versión normal.

Para publicar con una clave propia, proporciona `LIBREAI_KEYSTORE`, `LIBREAI_KEY_ALIAS`, `LIBREAI_KEYSTORE_PASSWORD` y, si difiere, `LIBREAI_KEY_PASSWORD`. Se admiten también los nombres anteriores con prefijo `PULSAVOZ_`. Ejecuta `./build.sh --release` y contrasta la huella SHA-256 del certificado con la de tu APK instalado. El script exige una clave configurada para esta opción y comprueba la firma y la alineación antes de colocar el APK en su ruta final. No subas el almacén, las contraseñas ni los APK de prueba a Git.

## Pruebas

```bash
./tests/run.sh
```

La primera ejecución necesita también Maven 3.9, `curl`, `unzip`, `sha512sum` y acceso a Maven Central y Google Maven. Usa Java 21 para la matriz completa de Robolectric. Si compilas con JDK 17, puedes indicar `JAVA_TEST=/ruta/a/jdk21/bin/java`. Para ejecutar solo Android 15 usa `API_LIST=35 ./tests/run.sh`. Las dependencias de las pruebas quedan en `build/test-cache` y no se incorporan al APK.

La matriz cubre API 30, 33, 35 y 36. Comprueba los idiomas declarados en el APK, las variantes regionales, los plurales y el cambio de idioma con favoritos guardados. También incluye la migración de preferencias, los dos modos, búsquedas, nombres duplicados, rotación, pérdida de foco, bloqueo, cambios de paquete, registro local y pruebas de resolución. Para validar un teléfono real hay que repetir las cuatro comprobaciones de conexión con sus asistentes instalados.

Inspiración para el manejo del selector de Android en [AssistMapper](https://github.com/amirzaidi/AssistMapper) y [AnyAssistant](https://github.com/tytydraco/AnyAssistant).
