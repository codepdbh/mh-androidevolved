# Problemas conocidos (27-11-2026)

## Visibles en el juego

- **Vídeos Bink:** se decodifican vídeo y audio en la app (`runtime/bink_decoder.c`). En el S25 se ha visto la introducción del primer nivel. Falta comprobar al oído el nivel y la sincronía del sonido, que se calibró por medición. En los recorridos comparados con x86 los buffers del vídeo siguen a cero, como en la referencia.
- **El HUD queda bajo los controles táctiles.** En modo panorámico las barras, la silueta y el radar caen en la esquina inferior derecha, debajo de los botones.
- **Iluminación sin referencia directa.** Están implementadas las luces puntuales, direccionales y de foco por vértice, la etapa de textura 1, la generación de coordenadas en espacio de cámara y la niebla. No se ha podido comparar con el juego original en PC: las reglas del proyecto impiden ejecutarlo.
- **Brillo del personaje en Android (08-12).** El shader 3D suaviza la luz directa antes de saturar el color y conserva la contribución ambiente y emisiva. La dirección de las normales se corrige bajo escala no uniforme y se respeta el estado de normalización de Direct3D. El ajuste de profundidad de la sombra proyectada se limita a la comparación `LESSEQUAL`.
  - El renderer compiló para ARM64, la prueba sintética de normales pasó y `glslc` comprobó los shaders en ES 3.10 para SPIR-V. Se enlazó la biblioteca, se firmó la APK y se verificó su SHA-256 tras instalarla en el S25 Ultra mediante actualización. La instalación siguió a la reconexión del teléfono.
  - La app llegó al primer nivel y la sombra se ve sobre el suelo. Un fotograma registró dos dibujos de sombra con lectura de profundidad `LESSEQUAL` y sin escritura. El brazo sigue claro frente al entorno y las capturas anterior y nueva tienen distinta pose y cámara, así que la comparación visual no demuestra cuánto se redujo su brillo. En la muestra final del nivel se observaron 75–89 fps, sin una medición controlada de rendimiento.
  - Evidencia local en `logs/dec08-lighting-build.json` y `logs/dec08-light-after-frame.stdout.log`. Las capturas quedan en `private/evidence/`.
  - Segunda corrección del 08-12. La traza mostró que el material opaco de dos capas del personaje combina la textura base y un tinte sin usar el color de iluminación por vértice. El shader aplica una fracción de esa iluminación después del tinte. Se compiló y verificó la APK instalada en el S25.
  - Durante la misma partida del primer nivel se alternó la corrección, sin cambiar la cámara mediante los controles. En dos capturas por estado, la luma mediana del antebrazo bajó de 149 a 101 en una escala de 0 a 255 (aprox. 32 %), mientras que la zona de referencia de la calle se mantuvo cerca de 45. La sombra siguió visible. Se restauró la propiedad de diagnóstico y quedó activa la corrección por defecto. La muestra demuestra el efecto en esa escena. Registro local en `logs/dec08-material-device-result.json`.
- **Funciones aún no implementadas en los renderers:**
  - stencil;
  - etapas de textura 2 y siguientes;
  - mipmaps, de los que solo se usa el nivel 0;
  - luz especular (`D3DRS_SPECULARENABLE`);
  - puntos y líneas no pretransformados;
  - borde de color de `D3DTADDRESS_BORDER`, que se trata como CLAMP.
- **El renderer de referencia por software** (`runtime/sw_renderer.c`, solo para diagnóstico en PC) no tiene niebla ni etapa 1.

## Cobertura y validación

- La validación compara 18 escenarios (menús en cuatro idiomas, controles, partes del primer nivel y guardado) con la ejecución x86 de referencia. Fuera de esos recorridos no hay garantía de equivalencia. Si se llega a una función no traducida, el juego se detiene de forma controlada.
- El reloj en tiempo real (opción del launcher) es más fluido, pero queda fuera de los recorridos validados, que usan el reloj virtual.
- La FPU se modela con `double`: no hay precisión extendida de 80 bits. Se emula el control de precisión de 24 bits.
- Tras `IMUL`, Intel no define SF/ZF/AF/PF. Si algún código dependiera de esas banderas, la traducción no garantizaría el valor del hardware real.
- El código traducido corre en un solo hilo del host. Los accesos a memoria del juego no son `volatile`, lo que es correcto solo con un hilo. `MH_RECOMP_VOLATILE_MEMORY` restaura los accesos `volatile`.

## Historial

- El bloqueo de arranque por protección, documentado en `BOOT_PROTECTION_BLOCKER.md`, ya no impide ejecutar el juego.
- Los problemas antiguos de verificación ARM64, NaN x87 y `fdivp` que figuraban aquí se resolvieron en sesiones anteriores; están en `STATUS.md`.
