package br.edu.pucminas.moeda.service;

import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ConfiguracaoSistemaService {
    public record Revisao(long versao, int moedasSemestre, Integer validadeCupomDias) {}

    private final JdbcTemplate jdbc;

    public ConfiguracaoSistemaService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Revisao vigente() {
        return jdbc.queryForObject("""
                SELECT c.versao, c.moedas_semestre, c.validade_cupom_dias
                FROM configuracao_vigente v JOIN configuracao_sistema c ON c.versao = v.versao
                WHERE v.id = 1
                """, (rs, row) -> new Revisao(rs.getLong("versao"), rs.getInt("moedas_semestre"),
                rs.getObject("validade_cupom_dias", Integer.class)));
    }

    public static String periodo(LocalDate data) {
        return data.getYear() + "-" + (data.getMonthValue() <= 6 ? "1" : "2");
    }

    public int moedasPara(String periodo) {
        return jdbc.queryForObject("""
                SELECT moedas_semestre FROM configuracao_sistema
                WHERE periodo_credito IS NULL OR periodo_credito <= ?
                ORDER BY versao DESC LIMIT 1
                """, Integer.class, periodo);
    }

    @Transactional
    public Revisao atualizar(long versao, int moedasSemestre, Integer validadeCupomDias, String autor) {
        long atual = jdbc.queryForObject(
                "SELECT versao FROM configuracao_vigente WHERE id = 1 FOR UPDATE", Long.class);
        if (atual != versao) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A configuração foi alterada. Recarregue os valores e tente novamente.");
        }
        long proxima = atual + 1;
        jdbc.update("""
                INSERT INTO configuracao_sistema (versao, moedas_semestre, validade_cupom_dias, periodo_credito, alterado_por)
                VALUES (?, ?, ?, ?, ?)
                """, proxima, moedasSemestre, validadeCupomDias, periodo(LocalDate.now().plusMonths(6)), autor);
        jdbc.update("UPDATE configuracao_vigente SET versao = ? WHERE id = 1", proxima);
        return new Revisao(proxima, moedasSemestre, validadeCupomDias);
    }
}
