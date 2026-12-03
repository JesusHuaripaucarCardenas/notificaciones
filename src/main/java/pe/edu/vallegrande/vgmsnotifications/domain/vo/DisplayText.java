package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.util.regex.Pattern;

/**
 * Normaliza un texto que el cliente aporta y que termina dentro del mensaje de
 * una notificación (SEC-016): quita caracteres de control e invisibles de
 * formato, los signos {@code <} y {@code >} (no se puede colar marcado en la
 * bandeja) y colapsa los espacios.
 *
 * <p>No codifica a HTML: el front muestra el texto como texto (interpolación
 * escapada), y codificarlo aquí lo mostraría con entidades visibles.</p>
 */
public final class DisplayText {

    /** Controles (saltos, tabulaciones, NUL...), formato invisible (RTL override, zero-width) y marcado. */
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cf}<>]");

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private DisplayText() {
    }

    /** Texto seguro para mostrarse en una línea; vacío si no queda nada legible. */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String withoutUnsafe = UNSAFE.matcher(raw).replaceAll(" ");
        return SPACES.matcher(withoutUnsafe).replaceAll(" ").trim();
    }
}
