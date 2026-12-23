# Controles: asignación y comprobación (18-12-2026)

Las teclas son las predeterminadas de la pantalla REMAP CONTROLS del juego. Cada control se probó en el juego traducido en el PC, en el primer nivel, con la entrada por la misma vía que usa la app (`mh_port_set_key`, `mh_port_mouse_move`, `mh_port_mouse_wheel`), y se comparó con la misma ejecución sin pulsarlo (`tests/controls_native.c`).

| Botón táctil | Entrada | Efecto observado |
|---|---|---|
| Stick | flechas | avanza, retrocede y se desplaza a ambos lados |
| Correr | Shift izq. | corre; el radar marca el ruido en rojo |
| Sigilo (fijo) | Ctrl izq. | avanza despacio y sin ruido |
| Ataque | ratón izq. (ACTION) | golpea |
| Ataque 2 | ratón der. (ACTION2) | golpea; no fija objetivo |
| Usar | Espacio | se pega a la pared |
| OK | Intro | acepta en los menús; en la partida es otro «usar» |
| Pausa | Esc | abre el menú de pausa |
| Mirar atrás | F | gira la cámara mientras se mantiene |
| Primera persona | X | cambia de vista |
| Asomarse izq. / der. | Q / E | se inclina; una pared a ese lado lo impide |
| Arma siguiente | rueda abajo | pasa a la siguiente casilla ocupada |
| Arma anterior | rueda arriba | casilla anterior; el primer paso puede volver a la misma arma, como en el código original |
| Cambiar inventario | Tab | cambia de arma |
| Objetos 1 a 4 | 1 a 4 | casillas verde, azul, roja y amarilla |
| Recargar | R | llega al juego; **sin comprobar su efecto**: no hay armas de fuego en el primer nivel |
| Arrastrar a la derecha | movimiento del ratón | gira la cámara en los dos ejes |

Un toque de un solo fotograma basta para atacar y para cambiar de arma.

## Textos de los botones

Debajo de cada control aparece en letra pequeña el nombre de su acción, en el idioma elegido en el launcher (inglés, español, francés, alemán o italiano). El lápiz abre el editor, donde el botón «Textos: sí/no» los muestra u oculta; la elección se guarda y restablecer la posición de los botones no la cambia. Con la disposición predeterminada, una simulación en el PC con las medidas del S25 y del Redmi Note 8 no encontró solapes en ningún idioma. En el S25 se comprobaron en español los textos y el interruptor (18-12-2026), con una disposición personalizada que se conservó.

## Menús y partida

En los menús (principal, guardado, pausa y opciones) solo aparecen cuatro flechas en cruz donde está el stick, «Aceptar», «Atrás» (que es la pausa / Escape) y el lápiz. El resto de la pantalla sirve de ratón. En partida y en las cinemáticas del motor vuelven todos los botones. El cambio sigue la variable del juego `0x7aa7d8`: vale 1 dentro de un nivel y 0 en cualquier menú. Se comprobó en 23 estados en el PC y en el Redmi Note 8 (23-12-2026).

## Límites

- **Con una sola arma no hay cambio.** Las armas verdes (bolsa, cristal, alambre) comparten casilla: al recoger una se sustituye la anterior. En el primer nivel solo hay armas verdes, así que los botones de arma no cambian nada hasta tener una de otro color.
- Para probar el cambio se crearon objetos con el comando de script del juego (`0x49a5c0`), asignándoles casillas distintas. La selección, la animación y el HUD son del juego.
- El personaje no responde hasta que termina la introducción del tutorial.
- La parte táctil (posición de los botones, varios dedos) no la cubre esta prueba: necesita el teléfono.
