# Android

## ARM32 experimental

La variante privada `armeabi-v7a` requiere Android 10 o posterior. Usa el identificador `com.manhuntae.android.arm32`, por lo que puede instalarse junto con ARM64 en un dispositivo que admita ambas ABI. El lector de diagnóstico conserva offsets de 64 bits en ambas variantes.

```powershell
python -c "from scripts import worksafe as w; print(w.check_android_cmake(abi='armeabi-v7a'))"
python -c "from scripts import worksafe as w; print(w.build_game_library(abi='armeabi-v7a'))"
python -c "from scripts import worksafe as w; print(w.build_diagnostic_apk(abi='armeabi-v7a'))"
```

La APK se genera en `build/android-diagnostic-apk/armeabi-v7a/`. Se verificaron la firma, la ABI y el contenido del paquete. La prueba de arranque sigue pendiente porque el S25 conectado solo admite `arm64-v8a`. Tras el bloqueo inicial por memoria, CMake completó con el mínimo supervisado de 1536 MiB libres. Los hashes y los resultados de empaquetado están en `logs/android-apk-verification.json`.

Para preparar una APK de diagnóstico con alcance público, compila primero el runtime ARM64 con `check_android_cmake()` y empaqueta con `build_diagnostic_apk(public_only=True)`. Esta variante contiene el launcher y el autodiagnóstico. Las APK con la biblioteca traducida siguen siendo privadas.

2026-11-16: la app incorpora un autodiagnóstico del runtime en ARM64 (`native_selftest.c`): memoria invitada, `rep movs` comprobado frente al modelo x86 y semántica x87. Tras verificar `manhunt.exe` por SHA-256, la app vuelve a leerlo por un descriptor de solo lectura de SAF con `mh_ro_read_guest`, la misma capa que usa el envoltorio traducido de ReadFile, y compara los bytes. El botón «Ejecutar prueba de código traducido» ejecuta en un proceso separado la candidata de tiempo traducida y compara los SHA-256 de su salida con los registrados en `validated.json`, que solo se genera cuando ese mismo binario coincide con Unicorn x86 en el S25. Ese binario contiene código derivado del juego: `build_diagnostic_apk()` lo incluye solo si existe en `private/` y su hash coincide con el validado, y entonces la APK resultante es **privada** y no debe distribuirse. Con las fuentes públicas, la APK sale sin él y el botón lo explica. Para actualizar la app instalada sin perder el permiso de la carpeta: `python tools/deploy_diagnostic_app.py` (valida en el S25, compila y ejecuta `update_diagnostic_on_s25()`, que usa `adb install -r` solo si el paquete ya existe).

Actualización posterior: el usuario seleccionó la carpeta y la actividad mostró los resultados correctos de memoria nativa e identificación/análisis PE; ver `docs/evidence/S25_DIAGNOSTIC_APK.md`. No se han probado todos los ciclos de vida ni los datos restantes.

Actualización del 2026-11-13: el perfil supervisado `build_diagnostic_apk()` compiló y firmó localmente una APK de diagnóstico mediante herramientas del SDK en procesos secuenciales limitados, sin Gradle. Su instalación en el S25 y el arranque frío de `MainActivity` fueron confirmados por ADB; no se comprobó todavía la interacción del selector ni el resultado JNI en la pantalla. La APK contiene código de diagnóstico e imágenes propias, no datos del juego; **no es jugable**. El directorio de datos del usuario en el teléfono es `/sdcard/mh-androidevolved`. Gradle y la compilación de distribución siguen sin validarse.

Proyecto Java/Gradle para Android 10+, SDK de compilación 35, plugin Android 8.10.1 y arquitectura ARM64. El launcher usa Storage Access Framework y conserva permiso de lectura. Calcula SHA-256 del `manhunt.exe` directamente presente en la carpeta y reconoce el hash inventariado; no verifica los demás archivos ni acredita compatibilidad. Muestra una vista previa de controles y deja desactivado el botón de jugar.

El launcher carga `libmh_runtime.so` mediante JNI y pide una comprobación básica de memoria sobre un búfer de prueba. Para el ejecutable identificado vuelve a verificar el hash y solicita al código nativo un mapeo PE y enumeración de importaciones en memoria, sin ejecutar el archivo ni escribirlo. No resuelve las importaciones. Son diagnósticos: no validan el runtime completo. El archivo Java compiló por separado contra Android 35. La biblioteca JNI se compiló y enlazó para AArch64 tanto directamente con Clang como mediante el CMake del proyecto; se comprobaron ambas exportaciones JNI. Un arnés con tabla JNI simulada en Windows x64 verificó el diagnóstico, el rechazo por tamaño y el mapeo de PE válido e inválido; el hash del archivo original no cambió. Este arnés no sustituye una prueba Android: la biblioteca no se ha cargado en Android ni se ha probado su ciclo de vida.

El supervisor admite una compilación Gradle 8.11.1 offline con un trabajador y límites por Job Object, y exige 4096 MiB de memoria libre. No se ha ejecutado por presión de memoria; su árbol real sigue sin comprobarse. La ruta CMake nativa sí se probó con un trabajador y un límite de 512 MiB: el primer intento agotó la cuota de cuatro procesos al iniciar el enlazador; con ocho procesos máximos completó. No existe wrapper ni APK y no se ha ejecutado la aplicación en un dispositivo.

Se prepararon dos ejecutables ARM64 de pruebas sintéticas en `build/device-tests/`, con hashes en su manifiesto. Ambos pasaron en un Galaxy S25 Ultra (`SM-S938B`) sin datos comerciales ni gráficos; ver `docs/evidence/S25_ARM64_SYNTHETIC_TESTS.md`. No son una APK ni una prueba de gameplay.

Para una prueba autorizada en un Galaxy S25, el supervisor exige un único dispositivo ADB autorizado, verifica modelo y ABI, crea un directorio temporal propio, copia solo esos dos binarios, comprueba sus hashes y los ejecuta. Después elimina exactamente esos archivos y su directorio, sin borrado recursivo. Si el teléfono se desconecta, la limpieza puede fallar y debe revisarse el registro. El flujo se ha probado tanto con ADB simulado para rechazo y limpieza como en el S25 indicado arriba.

Hay además una prueba sintética ARM64 de despacho, compilada y verificada, con un perfil separado para comprobar llamadas válidas y fallos esperados. Un intento real se interrumpió por un reinicio de ADB antes de ejecutar la prueba; posteriormente una inspección de solo lectura no encontró directorios temporales del proyecto. Se preparó un perfil de una sola sesión para transferir, verificar, ejecutar y limpiar; pasó pruebas simuladas y de sintaxis, pero su intento real quedó aplazado por memoria insuficiente. La prueba de despacho todavía no está probada en Android.
