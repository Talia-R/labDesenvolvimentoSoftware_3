package br.edu.pucminas.moeda.model;

public enum EstadoResgate {
    SOLICITADO {
        @Override public EstadoResgate enviar() { return AGUARDANDO_UTILIZACAO; }
        @Override public EstadoResgate cancelar(boolean vencido) { return CANCELADO; }
    },
    AGUARDANDO_UTILIZACAO {
        @Override public EstadoResgate confirmar(boolean vencido) {
            verificarPrazo(vencido);
            return CONFIRMADO;
        }

        @Override public EstadoResgate cancelar(boolean vencido) {
            verificarPrazo(vencido);
            return CANCELADO;
        }

        @Override public EstadoResgate expirar(boolean vencido) {
            if (!vencido) throw invalida();
            return EXPIRADO;
        }
    },
    CONFIRMADO, CANCELADO, EXPIRADO;

    public EstadoResgate enviar() { throw invalida(); }
    public EstadoResgate confirmar(boolean vencido) { throw invalida(); }
    public EstadoResgate cancelar(boolean vencido) { throw invalida(); }
    public EstadoResgate expirar(boolean vencido) { throw invalida(); }

    private static void verificarPrazo(boolean vencido) {
        if (vencido) throw new IllegalArgumentException("Cupom expirado");
    }

    private static IllegalArgumentException invalida() {
        return new IllegalArgumentException("Operacao incompativel com o estado do resgate");
    }
}
