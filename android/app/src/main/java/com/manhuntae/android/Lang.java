package com.manhuntae.android;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.Locale;

/**
 * Launcher texts in Spanish, English or Portuguese, chosen with the flags on the first launch (as in
 * the other ports). The Spanish text is the key: a missing translation shows the Spanish original.
 * The game's own language and the touch-control captions are chosen apart ("Idioma del juego").
 */
final class Lang {
    static final String ES = "es", EN = "en", PT = "pt";
    /** {code, flag, name}, in the order of the picker. */
    static final String[][] CHOICES = {{ES, "🇪🇸", "Español"}, {EN, "🇬🇧", "English"}, {PT, "🇧🇷", "Português"}};
    private static final String PREFS = "launcher", KEY = "launcher_language";
    private static String current;
    private static final HashMap<String, String[]> TEXTS = new HashMap<>();
    private Lang() {}

    private static SharedPreferences prefs(Context context) { return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    static boolean chosen(Context context) { return !prefs(context).getString(KEY, "").isEmpty(); }
    static String code(Context context) {
        if (current == null) current = prefs(context).getString(KEY, "");
        if (current.isEmpty()) {   // before the choice: the phone's, Spanish otherwise
            String phone = Locale.getDefault().getLanguage();
            return phone.equals(EN) || phone.equals(PT) ? phone : ES;
        }
        return current;
    }
    static void set(Context context, String code) { current = code; prefs(context).edit().putString(KEY, code).apply(); }
    static String name(Context context) {
        String code = code(context);
        for (String[] choice : CHOICES) if (choice[0].equals(code)) return choice[1] + "  " + choice[2];
        return code;
    }
    static String t(Context context, String spanish, Object... args) {
        String code = code(context), text = spanish;
        if (!code.equals(ES)) {
            String[] other = TEXTS.get(spanish);
            if (other != null) text = other[code.equals(EN) ? 0 : 1];
        }
        return args.length == 0 ? text : String.format(Locale.ROOT, text, args);
    }
    private static void add(String es, String en, String pt) { TEXTS.put(es, new String[] {en, pt}); }

    static {
        add("ARCHIVOS DEL JUEGO", "GAME FILES", "ARQUIVOS DO JOGO");
        add("OPCIONES", "OPTIONS", "OPÇÕES");
        add("JUGAR", "PLAY", "JOGAR");
        add("PC · recompilado de forma nativa para Android", "PC · natively recompiled for Android", "PC · recompilado nativamente para Android");
        add("Versión %s · en desarrollo", "Version %s · in development", "Versão %s · em desenvolvimento");
        add("Versión %s", "Version %s", "Versão %s");
        add("Se aplican al pulsar JUGAR.", "Applied when you press PLAY.", "Aplicadas ao tocar em JOGAR.");
        add("Permitir acceso a los archivos", "Allow file access", "Permitir acesso aos arquivos");
        add("Permite el acceso a archivos para leer la carpeta %s.", "Allow file access to read the %s folder.", "Permita o acesso aos arquivos para ler a pasta %s.");
        add("Memoria interna/mh-androidevolved", "Internal storage/mh-androidevolved", "Armazenamento interno/mh-androidevolved");
        add("Copia la carpeta de tu juego (manhunt.exe y sus carpetas) dentro de:\n%s",
                "Copy your game folder (manhunt.exe and its folders) into:\n%s", "Copie a pasta do seu jogo (manhunt.exe e suas pastas) para:\n%s");
        add("Los archivos están en «%s»: mueve su contenido directamente a %s.",
                "The files are in “%s”: move its contents directly into %s.", "Os arquivos estão em “%s”: mova o conteúdo diretamente para %s.");
        add("Falta manhunt.exe", "manhunt.exe is missing", "Falta manhunt.exe");
        add("Carpetas del juego", "Game folders", "Pastas do jogo");
        add("Faltan carpetas: %s", "Missing folders: %s", "Faltam pastas: %s");
        add("Esta compilación no incluye el juego traducido", "This build does not include the translated game", "Esta versão não inclui o jogo traduzido");
        add("versión compatible", "supported version", "versão compatível");
        add("versión desconocida", "unknown version", "versão desconhecida");
        add("comprobando…", "checking…", "verificando…");
        add("No incluye archivos del juego: usa tu propia copia de Manhunt para PC.",
                "No game files included: use your own copy of Manhunt for PC.", "Não inclui arquivos do jogo: use sua própria cópia de Manhunt para PC.");
        add("Reportar un problema", "Report a problem", "Relatar um problema");
        add("Reportar", "Report", "Relatar");
        add("Canal oficial", "Official channel", "Canal oficial");
        add("Idioma del launcher", "Launcher language", "Idioma do launcher");
        add("Idioma del juego", "Game language", "Idioma do jogo");
        add("Resolución interna", "Internal resolution", "Resolução interna");
        add("Pantalla", "Screen", "Tela");
        add("Automática", "Automatic", "Automática");
        add("Imagen", "Picture", "Imagem");
        add("4:3 con bandas", "4:3 with bars", "4:3 com barras");
        add("Estirada", "Stretched", "Esticada");
        add("Panorámica", "Widescreen", "Panorâmica");
        add("Controles táctiles", "Touch controls", "Controles de toque");
        add("Reloj en tiempo real (experimental)", "Real-time clock (experimental)", "Relógio em tempo real (experimental)");
        add("Sí", "On", "Sim");
        add("No", "Off", "Não");
        add("Buscar actualizaciones", "Check for updates", "Procurar atualizações");
        add("Comprobando GitHub…", "Checking GitHub…", "Verificando o GitHub…");
        add("Issue en GitHub", "GitHub issue", "Issue no GitHub");
        add("Problemas reportados", "Reported problems", "Problemas relatados");
        add("Diagnóstico técnico", "Technical diagnostics", "Diagnóstico técnico");
        add("Pruebas del port", "Port self-tests", "Testes do port");
        add("Código fuente", "Source code", "Código-fonte");
        add("Puedes cambiarlo después en Opciones.", "You can change it later in Options.", "Você pode mudar depois em Opções.");
        add("Cancelar", "Cancel", "Cancelar");
        add("Aceptar", "OK", "OK");
        add("Cerrar", "Close", "Fechar");
        add("Copiar", "Copy", "Copiar");
        add("Copiado", "Copied", "Copiado");
        add("Actualizaciones", "Updates", "Atualizações");
        add("Actualizar", "Update", "Atualizar");
        add("Más tarde", "Later", "Mais tarde");
        add("Ahora no", "Not now", "Agora não");
        add("Ver en GitHub", "View on GitHub", "Ver no GitHub");
        add("Nueva versión disponible: %s", "New version available: %s", "Nova versão disponível: %s");
        add("Puedes descargarla desde GitHub o seguir jugando con esta versión. Instala el APK encima del actual para conservar tus partidas y ajustes.",
                "You can download it from GitHub or keep playing this version. Install the APK over the current one to keep your saves and settings.",
                "Você pode baixá-la no GitHub ou continuar jogando esta versão. Instale o APK por cima do atual para manter seus saves e ajustes.");
        add("Tienes la versión %s. No hay una versión más reciente en GitHub.", "You have version %s. There is no newer version on GitHub.",
                "Você tem a versão %s. Não há versão mais recente no GitHub.");
        add("No se pudo consultar GitHub. Comprueba tu conexión e inténtalo después.", "GitHub could not be reached. Check your connection and try again later.",
                "Não foi possível consultar o GitHub. Verifique sua conexão e tente depois.");
        add("¡Actualizado a la versión %s!", "Updated to version %s!", "Atualizado para a versão %s!");
        add("Cargando las novedades…", "Loading what's new…", "Carregando as novidades…");
        add("No se pudieron cargar las novedades (sin conexión o aún no publicadas). Puedes verlas en GitHub.",
                "What's new could not be loaded (offline or not published yet). You can read it on GitHub.",
                "Não foi possível carregar as novidades (sem conexão ou ainda não publicadas). Você pode vê-las no GitHub.");
        add("La última partida terminó mal", "The last session ended badly", "A última partida terminou mal");
        add("%s.\n\n¿Quieres contarlo en GitHub? El registro técnico ya irá escrito.", "%s.\n\nDo you want to report it on GitHub? The technical log will already be filled in.",
                "%s.\n\nQuer relatar no GitHub? O registro técnico já irá preenchido.");
        add("El juego se cerró inesperadamente", "The game closed unexpectedly", "O jogo fechou inesperadamente");
        add("El juego dejó de responder", "The game stopped responding", "O jogo parou de responder");
        add("El juego se detuvo en una parte aún no traducida", "The game stopped at a part not translated yet", "O jogo parou em uma parte ainda não traduzida");
        add("Error o fallo", "Bug", "Erro ou falha");
        add("Cierre o bloqueo", "Crash or freeze", "Fechamento ou travamento");
        add("Controles", "Controls", "Controles");
        add("Gráficos o sonido", "Graphics or sound", "Gráficos ou som");
        add("Rendimiento", "Performance", "Desempenho");
        add("Sugerencia", "Suggestion", "Sugestão");
        add("Título corto (por ejemplo: no puedo cambiar de arma)", "Short title (for example: I can't switch weapons)", "Título curto (por exemplo: não consigo trocar de arma)");
        add("Qué pasó y en qué parte del juego", "What happened and where in the game", "O que aconteceu e em que parte do jogo");
        add("Se abrirá GitHub con tu texto, el modelo del móvil, las opciones y las líneas de error del juego ya escritos. Solo tienes que revisar y pulsar el botón para enviar (necesitas una cuenta de GitHub). El reporte es público. No incluye archivos del juego ni partidas.",
                "GitHub will open with your text, the phone model, the options and the game's error lines already filled in. Just review it and press the button to submit (you need a GitHub account). The report is public. It does not include game files or saves.",
                "O GitHub abrirá com seu texto, o modelo do celular, as opções e as linhas de erro do jogo já preenchidos. Basta revisar e tocar no botão para enviar (é preciso uma conta do GitHub). O relato é público. Não inclui arquivos do jogo nem saves.");
        add("Abrir GitHub", "Open GitHub", "Abrir GitHub");
        add("Guardar ZIP", "Save ZIP", "Salvar ZIP");
        add("Guardado en: ", "Saved to: ", "Salvo em: ");
        add("Preparando el registro…", "Preparing the log…", "Preparando o registro…");
        add("No se pudo preparar el registro: ", "The log could not be prepared: ", "Não foi possível preparar o registro: ");
        add("No hay un navegador para abrir %s", "There is no browser to open %s", "Não há navegador para abrir %s");
        add("Ejecutando las pruebas…", "Running the tests…", "Executando os testes…");
        add("Diagnóstico nativo no disponible.", "Native diagnostics unavailable.", "Diagnóstico nativo indisponível.");
        add("manhunt.exe no encontrado en %s.", "manhunt.exe not found in %s.", "manhunt.exe não encontrado em %s.");
        add("manhunt.exe: versión desconocida (no es la versión comprobada).", "manhunt.exe: unknown version (not the tested one).",
                "manhunt.exe: versão desconhecida (não é a versão testada).");
    }
}
