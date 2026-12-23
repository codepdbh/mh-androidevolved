# Manhunt: Android Evolved

Proyecto experimental para llevar Manhunt PC a Android ARM64 mediante recompilación estática. El código x86 del juego se traduce a C, se compila para ARM64 y se ejecuta sobre un runtime propio. El runtime emula Win32, Direct3D 8 (sobre OpenGL ES 3), DirectInput, Miles y Bink.

**Estado (27-11-2026):** en un Galaxy S25 Ultra funcionan el menú, las cinemáticas y el primer nivel, a 65–74 fps, con controles táctiles. Fuera de los recorridos validados el juego puede detenerse en funciones aún no traducidas. Detalles en [estado vigente](docs/CURRENT_STATE.md), [problemas conocidos](docs/KNOWN_ISSUES.md) e [historial](docs/STATUS.md).

## Instalar y jugar

1. Descarga la APK de la [última versión](https://github.com/codepdbh/mh-androidevolved/releases/latest): la que termina en `-arm64.apk` (casi todos los móviles) o la ARM32 experimental.
2. Copia tu propia copia de Manhunt para PC (la carpeta con `manhunt.exe`, `levels`, `audio`, `pictures`, `scripts`…) en la memoria interna, en `mh-androidevolved`.
3. Abre la app, permite el acceso a los archivos y pulsa **JUGAR**.

El launcher comprueba los archivos y la versión del ejecutable. Desde **Opciones** se eligen el idioma del launcher y el del juego, la resolución, la imagen y los controles táctiles. También avisa cuando hay una versión nueva en GitHub. Las versiones nuevas se instalan encima de la anterior y conservan las partidas.

## Reportar problemas

En el launcher, **Reportar un problema** abre un formulario corto: tipo, título y qué pasó. Después abre GitHub con tu texto, el modelo del móvil, las opciones y las líneas de error del juego ya escritos, y tú decides si lo envías. Si una partida termina con un cierre o en una parte aún no traducida, el launcher lo ofrece al volver. Nunca se envían archivos del juego ni partidas. También puedes [abrir un issue](https://github.com/codepdbh/mh-androidevolved/issues/new/choose) desde la web.

## Qué hay en este repositorio y qué no

- **Sí está:** runtime, renderers, herramientas de traducción y validación, launcher Android y documentación.
- **No está:** la copia del juego, el código traducido ni las capturas con contenido del juego. Hace falta una copia legítima propia para generarlos.
- **En las versiones (Releases):** APK de avance con el código del juego ya traducido. No incluyen ningún archivo del juego original: hay que aportar la copia propia.
- **Seguridad del entorno de trabajo:** el juego original no se ejecuta en el PC. Toda ejecución pasa por `scripts/worksafe.py`. Ver [política de trabajo seguro](docs/WORK_SAFE_POLICY.md).

## Licencias de terceros

- `runtime/bink_decoder.c` y `runtime/bink_tables.h` derivan del decodificador Bink de FFmpeg. Igual que el original, están bajo la **GNU LGPL 2.1 o posterior**: <https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html>.
- La traducción usa PCRecomp en una revisión fijada, según `docs/`.

## Herramientas

- Inventario estático (requiere Python y `pefile`): `python tools/pe_inventory.py "Manhunt Collection/Manhunt"`. No ejecuta los archivos examinados.
- Pruebas del supervisor: `python tests/test_worksafe.py`.
