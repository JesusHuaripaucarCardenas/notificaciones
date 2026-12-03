package pe.edu.vallegrande.vgmsnotifications.domain.exception;

/**
 * Una fuente (citas, medicamentos, terapias o consultas) no se pudo revisar.
 *
 * <p>Es el error con el que termina la revisión cuando alguna fuente falló:
 * las demás se revisan igual y, al final, el planificador recibe este error y
 * lo deja en el log. Solo lleva el nombre de la fuente y el tipo de la falla
 * original; no la encadena como causa, porque su mensaje puede traer la URL o
 * el cuerpo de la respuesta de otro servicio (SEC-018).</p>
 */
public class SourceSweepException extends RuntimeException {

    private final String source;

    public SourceSweepException(String source, Throwable failure) {
        super("No se pudo revisar " + source + " (" + failure.getClass().getSimpleName() + ")", null, false, false);
        this.source = source;
    }

    public String getSource() {
        return source;
    }
}
