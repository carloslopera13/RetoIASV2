package co.cordillera.cancelaciones.domain.model;

public final class DatosSensibles {

    private static final int VISIBLES = 4;

    private DatosSensibles() {
    }

    public static String enmascarar(String valor) {
        if (valor == null) {
            return null;
        }
        String ultimos = valor.length() <= VISIBLES ? "" : valor.substring(valor.length() - VISIBLES);
        return "****" + ultimos;
    }
}
