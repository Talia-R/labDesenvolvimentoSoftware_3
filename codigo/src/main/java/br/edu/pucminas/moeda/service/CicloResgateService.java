package br.edu.pucminas.moeda.service;

import br.edu.pucminas.moeda.model.EstadoResgate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CicloResgateService {
    private record Resgate(long id, long aluno, long vantagem, int custo,
            boolean reserva, EstadoResgate estado, LocalDateTime vence) {
        boolean vencido(LocalDateTime agora) {
            return vence != null && vence.toLocalDate().isBefore(agora.toLocalDate());
        }
    }

    private final JdbcTemplate db;

    public CicloResgateService(JdbcTemplate db) {
        this.db = db;
    }

    private Resgate bloquear(String filtro, Object... args) {
        return db.query("""
                SELECT r.* FROM resgate r WHERE
                """ + " " + filtro + " FOR UPDATE", (rs, n) -> new Resgate(
                rs.getLong("id"), rs.getLong("id_aluno"), rs.getLong("id_vantagem"), rs.getInt("custo"),
                rs.getBoolean("estoque_reservado"), EstadoResgate.valueOf(rs.getString("estado")),
                rs.getObject("vence_em", LocalDateTime.class)), args)
                .stream().findFirst().orElseThrow(() -> new IllegalArgumentException("Resgate ou cupom inválido"));
    }

    private LocalDateTime agora() {
        return db.queryForObject("SELECT CURRENT_TIMESTAMP(6)", LocalDateTime.class);
    }

    @Transactional
    public void confirmar(long empresa, String codigo) {
        Resgate r = bloquear(
                "r.codigo=? AND EXISTS (SELECT 1 FROM vantagem v WHERE v.id=r.id_vantagem AND v.id_empresa=?)",
                codigo, empresa);
        LocalDateTime agora = agora();
        EstadoResgate destino = r.estado().confirmar(r.vencido(agora));
        db.update("UPDATE resgate SET estado=?, utilizado_em=?, encerrado_em=? WHERE id=?",
                destino.name(), agora, agora, r.id());
    }

    @Transactional
    public void cancelar(long id, long ator, boolean admin) {
        Resgate r = admin ? bloquear("r.id=?", id) : bloquear("r.id=? AND r.id_aluno=?", id, ator);
        LocalDateTime agora = agora();
        compensar(r, r.estado().cancelar(r.vencido(agora)), agora);
    }

    @Transactional
    public void expirar(long id) {
        Resgate r = bloquear("r.id=?", id);
        LocalDateTime agora = agora();
        if (r.estado() == EstadoResgate.AGUARDANDO_UTILIZACAO && r.vencido(agora)) {
            compensar(r, r.estado().expirar(true), agora);
        }
    }

    @Transactional
    public void registrarEnvioAluno(long id) {
        Resgate r = bloquear("r.id=?", id);
        if (r.estado() != EstadoResgate.SOLICITADO)
            return;
        EstadoResgate destino = r.estado().enviar();
        db.update("""
                UPDATE resgate SET estado=?, enviado_em=CURRENT_TIMESTAMP(6),
                    vence_em=TIMESTAMPADD(DAY,validade_dias,CURRENT_TIMESTAMP(6)) WHERE id=?
                """, destino.name(), id);
        db.update("INSERT INTO envio_resgate(id_resgate,destinatario) VALUES (?,'EMPRESA')", id);
    }

    public List<Map<String, Object>> listarAdministracao() {
        return db.queryForList("""
                SELECT r.id,r.estado,r.vence_em,v.titulo,a.nome AS aluno,
                    COALESCE(r.vence_em < CURRENT_DATE, 0) AS prazo_encerrado,
                    EXISTS(SELECT 1 FROM envio_resgate t WHERE t.id_resgate=r.id
                        AND t.destinatario='ALUNO' AND t.tentativas>=5 AND t.concluido=FALSE) AS falha_envio
                FROM resgate r JOIN vantagem v ON v.id=r.id_vantagem
                JOIN aluno a ON a.id_usuario=r.id_aluno ORDER BY r.id DESC
                """);
    }

    private void compensar(Resgate r, EstadoResgate destino, LocalDateTime agora) {
        if (r.reserva()) {
            db.update(
                    "UPDATE vantagem SET quantidade_disponivel=quantidade_disponivel+1 WHERE id=? AND quantidade_disponivel IS NOT NULL",
                    r.vantagem());
        }
        db.update("UPDATE conta_moedas SET saldo=saldo+? WHERE id_usuario=?", r.custo(), r.aluno());
        db.update("""
                INSERT INTO movimentacao_moedas(id_destino,tipo,quantidade,motivo,id_resgate_estornado)
                VALUES(?,'ESTORNO',?,?,?)
                """, r.aluno(), r.custo(), "Estorno de resgate " + r.id(), r.id());
        db.update("UPDATE resgate SET estado=?, encerrado_em=? WHERE id=?", destino.name(), agora, r.id());
    }
}
