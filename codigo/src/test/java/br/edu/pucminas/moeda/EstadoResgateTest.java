package br.edu.pucminas.moeda;

import br.edu.pucminas.moeda.model.EstadoResgate;
import org.junit.jupiter.api.Test;

import static br.edu.pucminas.moeda.model.EstadoResgate.*;
import static org.junit.jupiter.api.Assertions.*;

class EstadoResgateTest {
    @Test
    void permiteAsCincoTransicoes() {
        assertEquals(AGUARDANDO_UTILIZACAO, SOLICITADO.enviar());
        assertEquals(CANCELADO, SOLICITADO.cancelar(false));
        assertEquals(CONFIRMADO, AGUARDANDO_UTILIZACAO.confirmar(false));
        assertEquals(CANCELADO, AGUARDANDO_UTILIZACAO.cancelar(false));
        assertEquals(EXPIRADO, AGUARDANDO_UTILIZACAO.expirar(true));
    }

    @Test
    void validaPrazoEImpedeReabertura() {
        assertThrows(IllegalArgumentException.class, () -> SOLICITADO.confirmar(false));
        assertThrows(IllegalArgumentException.class, () -> AGUARDANDO_UTILIZACAO.confirmar(true));
        assertThrows(IllegalArgumentException.class, () -> AGUARDANDO_UTILIZACAO.cancelar(true));
        assertThrows(IllegalArgumentException.class, () -> AGUARDANDO_UTILIZACAO.expirar(false));
        for (EstadoResgate terminal : new EstadoResgate[]{CONFIRMADO, CANCELADO, EXPIRADO}) {
            assertThrows(IllegalArgumentException.class, terminal::enviar);
            assertThrows(IllegalArgumentException.class, () -> terminal.cancelar(false));
            assertThrows(IllegalArgumentException.class, () -> terminal.confirmar(false));
            assertThrows(IllegalArgumentException.class, () -> terminal.expirar(true));
        }
    }
}
