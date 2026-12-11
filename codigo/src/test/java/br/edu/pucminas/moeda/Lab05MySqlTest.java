package br.edu.pucminas.moeda;

import br.edu.pucminas.moeda.service.*;
import java.time.LocalDate;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "LAB05_TEST_MYSQL", matches = "true")
class Lab05MySqlTest {
    @Autowired JdbcTemplate db;
    @Autowired MeritoService merito;
    @Autowired CicloResgateService ciclo;
    @Autowired ConfiguracaoSistemaService config;
    @Autowired ProcessamentoResgate processamento;
    @MockitoBean NotificacaoService notificacao;

    @Test
    void publicaConfiguracaoSemAlterarCreditoDoPeriodoAtual() {
        var anterior = config.vigente();
        String atual = ConfiguracaoSistemaService.periodo(LocalDate.now());
        int moedas = config.moedasPara(atual);
        var nova = config.atualizar(anterior.versao(), moedas + 1, 45, "teste");
        assertEquals(nova, config.vigente());
        assertEquals(moedas, config.moedasPara(atual));
        assertEquals(moedas + 1, config.moedasPara(ConfiguracaoSistemaService.periodo(LocalDate.now().plusMonths(6))));
        var erro = assertThrows(ResponseStatusException.class,
                () -> config.atualizar(anterior.versao(), moedas, 30, "teste"));
        assertEquals(HttpStatus.CONFLICT, erro.getStatusCode());
    }

    @Test
    void emiteConfirmaCancelaEExpiraSemDuplicarCompensacao() throws Exception {
        long aluno = db.queryForObject("SELECT MIN(id_usuario) FROM aluno", Long.class);
        long vantagem = db.queryForObject("SELECT MIN(id) FROM vantagem", Long.class);
        long empresa = db.queryForObject("SELECT id_empresa FROM vantagem WHERE id=?", Long.class, vantagem);
        int custo = db.queryForObject("SELECT custo FROM vantagem WHERE id=?", Integer.class, vantagem);
        db.update("UPDATE conta_moedas SET saldo=? WHERE id_usuario=?", 3 * custo, aluno);
        db.update("UPDATE vantagem SET ativa=TRUE, quantidade_disponivel=3 WHERE id=?", vantagem);

        long confirmado = merito.resgatar(aluno, vantagem);
        doThrow(new IllegalStateException("SMTP indisponivel")).when(notificacao).enviarCupom(anyString(), anyString(), anyString());
        processamento.enviarCupons();
        assertEquals("SOLICITADO", estado(confirmado));
        String codigo = codigo(confirmado);
        assertNotNull(codigo);
        reset(notificacao);
        db.update("UPDATE envio_resgate SET proxima_tentativa=CURRENT_TIMESTAMP(6) WHERE id_resgate=?", confirmado);
        processamento.enviarCupons();
        assertEquals("AGUARDANDO_UTILIZACAO", estado(confirmado));
        assertEquals(codigo, codigo(confirmado));
        db.update("UPDATE resgate SET vence_em=CURRENT_DATE WHERE id=?", confirmado);
        processamento.expirarCupons();
        assertEquals("AGUARDANDO_UTILIZACAO", estado(confirmado));
        ciclo.confirmar(empresa, codigo);
        assertThrows(IllegalArgumentException.class, () -> ciclo.confirmar(empresa, codigo));
        assertEquals("CONFIRMADO", estado(confirmado));

        long cancelado = merito.resgatar(aluno, vantagem);
        ciclo.cancelar(cancelado, aluno, false);
        assertEquals("CANCELADO", estado(cancelado));

        long expirado = merito.resgatar(aluno, vantagem);
        processamento.enviarCupons();
        db.update("UPDATE resgate SET vence_em=CURRENT_DATE - INTERVAL 1 DAY WHERE id=?", expirado);
        assertThrows(IllegalArgumentException.class, () -> ciclo.confirmar(empresa, codigo(expirado)));
        assertThrows(IllegalArgumentException.class, () -> ciclo.cancelar(expirado, aluno, false));
        Callable<Void> expirar = () -> { ciclo.expirar(expirado); return null; };
        try (var executor = Executors.newFixedThreadPool(2)) {
            var primeira = executor.submit(expirar);
            var segunda = executor.submit(expirar);
            primeira.get();
            segunda.get();
        }
        assertEquals("EXPIRADO", estado(expirado));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM movimentacao_moedas WHERE id_resgate_estornado=?", Integer.class, expirado));
        assertEquals(2 * custo, db.queryForObject("SELECT saldo FROM conta_moedas WHERE id_usuario=?", Integer.class, aluno));
        assertEquals(2, db.queryForObject("SELECT quantidade_disponivel FROM vantagem WHERE id=?", Integer.class, vantagem));
    }

    private String estado(long id) {
        return db.queryForObject("SELECT estado FROM resgate WHERE id=?", String.class, id);
    }

    private String codigo(long id) {
        return db.queryForObject("SELECT codigo FROM resgate WHERE id=?", String.class, id);
    }
}
