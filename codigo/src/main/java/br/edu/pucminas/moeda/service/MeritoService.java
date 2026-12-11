package br.edu.pucminas.moeda.service;

import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MeritoService {
    private final JdbcTemplate db;
    private final NotificacaoService mail;

    private final ConfiguracaoSistemaService configuracao;

    public MeritoService(JdbcTemplate db, NotificacaoService mail, ConfiguracaoSistemaService configuracao) {
        this.configuracao = configuracao;
        this.db = db;
        this.mail = mail;
    }

    private ResponseStatusException error(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private boolean exists(String table, long id) {
        return db.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id_usuario=?", Integer.class, id) > 0;
    }

    private int saldo(long id) {
        var rows = db.queryForList("SELECT saldo FROM conta_moedas WHERE id_usuario=? FOR UPDATE", id);
        if (rows.isEmpty())
            throw error("Conta de moedas não encontrada");
        return ((Number) rows.get(0).get("saldo")).intValue();
    }

    private void movimentar(long id, int delta) {
        db.update("UPDATE conta_moedas SET saldo=saldo+? WHERE id_usuario=?", delta, id);
    }

    public List<Map<String, Object>> vantagens() {
        return db.queryForList(
                "SELECT v.id,v.id_empresa,v.titulo,v.descricao,v.foto_url,v.custo,v.quantidade_disponivel,v.categoria,e.nome AS empresa FROM vantagem v JOIN empresa_parceira e ON e.id_usuario=v.id_empresa WHERE v.ativa=TRUE ORDER BY v.id DESC");
    }

    public List<Map<String, Object>> minhasVantagens(long empresa) {
        return db.queryForList(
                "SELECT id,titulo,descricao,foto_url,custo,ativa,quantidade_disponivel,categoria FROM vantagem WHERE id_empresa=? ORDER BY id DESC",
                empresa);
    }

    private String normalizarCategoria(String categoria) {
        if (categoria == null || categoria.isBlank()) return null;
        String valor = categoria.trim();
        if (valor.length() > 80) throw error("Categoria deve ter no máximo 80 caracteres");
        return valor;
    }

    @Transactional
    public void criarVantagem(long empresa, String titulo, String descricao, String foto, int custo, Integer quantidade, String categoria) {
        categoria = normalizarCategoria(categoria);
        if (!exists("empresa_parceira", empresa))
            throw error("Empresa não encontrada");
        if (titulo == null || titulo.isBlank() || titulo.length() > 160 || descricao == null || descricao.isBlank()
                || descricao.length() > 2000 || foto == null || foto.isBlank() || foto.length() > 1000
                || !foto.matches("https?://.+") || custo <= 0 || (quantidade != null && quantidade < 0))
            throw error("Informe título, descrição, URL http(s) da foto e custo positivo");
        db.update("INSERT INTO vantagem(id_empresa,titulo,descricao,foto_url,custo,quantidade_disponivel,categoria) VALUES(?,?,?,?,?,?,?)", empresa,
                titulo.trim(), descricao.trim(), foto.trim(), custo, quantidade, categoria);
    }

    @Transactional
    public void alterarVantagem(long empresa, long id, String titulo, String descricao, String foto, int custo,
            boolean ativa, Integer quantidade, String categoria) {
        categoria = normalizarCategoria(categoria);
        if (titulo == null || titulo.isBlank() || descricao == null || descricao.isBlank() || foto == null
                || !foto.matches("https?://.+") || custo <= 0 || (quantidade != null && quantidade < 0))
            throw error("Dados da vantagem inválidos");
        if (db.update("UPDATE vantagem SET titulo=?,descricao=?,foto_url=?,custo=?,ativa=?,quantidade_disponivel=?,categoria=? WHERE id=? AND id_empresa=?",
                titulo, descricao, foto, custo, ativa, quantidade, categoria, id, empresa) == 0)
            throw error("Vantagem não encontrada");
    }

    @Transactional
    public void transferir(long professor, long aluno, int quantidade, String motivo) {
        if (quantidade <= 0 || motivo == null || motivo.isBlank() || motivo.length() > 1000)
            throw error("Informe quantidade positiva e justificativa obrigatória (até 1000 caracteres)");
        if (!exists("professor", professor) || !exists("aluno", aluno))
            throw error("Professor ou aluno não encontrado");
        int vinculados = db.queryForObject("SELECT COUNT(*) FROM professor_aluno WHERE id_professor=? AND id_aluno=?",
                Integer.class, professor, aluno);
        if (vinculados == 0)
            throw error("O aluno precisa estar vinculado ao professor");
        // Bloqueio em ordem fixa evita deadlocks entre transações concorrentes.
        int p = 0;
        for (long id : new long[] { Math.min(professor, aluno), Math.max(professor, aluno) }) {
            int current = saldo(id);
            if (id == professor)
                p = current;
        }
        if (p < quantidade)
            throw error("Saldo insuficiente");
        movimentar(professor, -quantidade);
        movimentar(aluno, quantidade);
        db.update(
                "INSERT INTO movimentacao_moedas(id_origem,id_destino,tipo,quantidade,motivo) VALUES(?,?,'TRANSFERENCIA',?,?)",
                professor, aluno, quantidade, motivo.trim());
        String email = db.queryForObject("SELECT email FROM aluno WHERE id_usuario=?", String.class, aluno);
        mail.aposCommit(email, "Você recebeu moedas!", "Você recebeu " + quantidade + " moedas. Motivo: " + motivo);
    }

    @Transactional
    public long resgatar(long aluno, long vantagem) {
        if (!exists("aluno", aluno))
            throw error("Aluno não encontrado");
        var v = db.queryForList(
                "SELECT v.id,v.custo,v.titulo,v.quantidade_disponivel,e.email FROM vantagem v JOIN empresa_parceira e ON e.id_usuario=v.id_empresa WHERE v.id=? AND v.ativa=TRUE FOR UPDATE",
                vantagem);
        if (v.isEmpty())
            throw error("Vantagem indisponível");
        Integer estoque = (Integer) v.get(0).get("quantidade_disponivel");
        if (estoque != null) {
            if (estoque <= 0) throw error("Vantagem esgotada");
            db.update("UPDATE vantagem SET quantidade_disponivel=quantidade_disponivel-1 WHERE id=?", vantagem);
        }
        int custo = ((Number) v.get(0).get("custo")).intValue();
        if (saldo(aluno) < custo)
            throw error("Saldo insuficiente");
        movimentar(aluno, -custo);
        db.update("""
                INSERT INTO resgate(id_aluno,id_vantagem,custo,validade_dias,estoque_reservado)
                VALUES(?,?,?,?,?)
                """, aluno, vantagem, custo, configuracao.vigente().validadeCupomDias(), estoque != null);
        long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        db.update("INSERT INTO envio_resgate(id_resgate,destinatario) VALUES (?,'ALUNO')", id);
        db.update("""
                INSERT INTO movimentacao_moedas(id_origem,tipo,quantidade,motivo)
                VALUES(?,'RESGATE',?,?)
                """, aluno, custo, "Resgate: " + v.get(0).get("titulo"));
        return id;
    }

    public List<Map<String, Object>> extrato(long user) {
        return db.queryForList(
                "SELECT id,tipo,quantidade,motivo,criado_em,id_origem,id_destino FROM movimentacao_moedas WHERE id_origem=? OR id_destino=? ORDER BY id DESC",
                user, user);
    }

    public Map<String, Object> painel(long id, String role) {
        if (!exists(role.equals("PROFESSOR") ? "professor" : role.equals("ALUNO") ? "aluno" : "empresa_parceira", id))
            throw error("Perfil não encontrado");
        int current = role.equals("EMPRESA") ? 0
                : db.queryForObject("SELECT saldo FROM conta_moedas WHERE id_usuario=?", Integer.class, id);
        return Map.of("saldo", current, "movimentacoes", role.equals("EMPRESA") ? List.of() : extrato(id));
    }

    public List<Map<String, Object>> alunosDoProfessor(long id) {
        return db.queryForList(
                "SELECT a.id_usuario AS id,a.nome,a.curso,pa.turma FROM aluno a JOIN professor_aluno pa ON pa.id_aluno=a.id_usuario WHERE pa.id_professor=? ORDER BY a.nome",
                id);
    }

    public List<Map<String, Object>> resgatesEmpresa(long id) {
        return db.queryForList(
                "SELECT r.id,r.codigo,r.custo,r.criado_em,r.utilizado_em,r.estado,r.vence_em,v.titulo,a.nome AS aluno FROM resgate r JOIN vantagem v ON v.id=r.id_vantagem JOIN aluno a ON a.id_usuario=r.id_aluno WHERE v.id_empresa=? ORDER BY r.id DESC",
                id);
    }

    public List<Map<String, Object>> resgatesAluno(long id) {
        return db.queryForList(
                """
                SELECT r.id,r.codigo,r.custo,r.criado_em,r.utilizado_em,r.estado,r.vence_em,v.titulo,
                    COALESCE(r.vence_em < CURRENT_DATE, 0) AS prazo_encerrado,
                    EXISTS(SELECT 1 FROM envio_resgate t WHERE t.id_resgate=r.id
                        AND t.destinatario='ALUNO' AND t.tentativas>=5 AND t.concluido=FALSE) AS falha_envio
                FROM resgate r JOIN vantagem v ON v.id=r.id_vantagem WHERE r.id_aluno=? ORDER BY r.id DESC
                """,
                id);
    }

    @Scheduled(fixedDelay = 3600000, initialDelay = 15000)
    @Transactional
    public void creditarSemestreAtual() {
        LocalDate now = LocalDate.now();
        String periodo = ConfiguracaoSistemaService.periodo(now);
        int moedas = configuracao.moedasPara(periodo);
        for (var prof : db.queryForList("SELECT id_usuario FROM professor")) {
            long id = ((Number) prof.get("id_usuario")).longValue();
            int inserted = db.update(
                    "INSERT IGNORE INTO recarga_semestre(id_professor,periodo,quantidade) VALUES(?,?,?)", id, periodo, moedas);
            if (inserted == 1) {
                db.update("UPDATE conta_moedas SET saldo=saldo+? WHERE id_usuario=?", moedas, id);
                db.update(
                        "INSERT INTO movimentacao_moedas(id_destino,tipo,quantidade,motivo) VALUES(?,'RECARGA',?,?)",
                        id, moedas, "Recarga semestral " + periodo);
            }
        }
    }
}
