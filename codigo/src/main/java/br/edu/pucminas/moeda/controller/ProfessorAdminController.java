package br.edu.pucminas.moeda.controller;

import java.util.List;
import br.edu.pucminas.moeda.service.ConfiguracaoSistemaService;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Statement;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/admin/professores")
public class ProfessorAdminController {
  private final JdbcTemplate jdbc;
  private final PasswordEncoder encoder;

  private final ConfiguracaoSistemaService configuracao;

  public ProfessorAdminController(JdbcTemplate jdbc, PasswordEncoder encoder, ConfiguracaoSistemaService configuracao) {
    this.configuracao = configuracao;
    this.jdbc = jdbc;
    this.encoder = encoder;
  }

  public record NovoProfessor(String nome, String cpf, String departamento, Long instituicaoId, String login,
      String senha) {
  }

  @PostMapping
  @Transactional
  public void cadastrar(@RequestBody NovoProfessor p) {
    if (p.nome() == null || p.nome().isBlank() || p.cpf() == null || !p.cpf().matches("\\d{11}")
        || p.departamento() == null || p.departamento().isBlank() || p.instituicaoId() == null || p.login() == null
        || p.login().isBlank() || p.senha() == null || p.senha().length() < 6)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Preencha os dados do professor e senha de no mínimo 6 caracteres");
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.update(conn -> {
      var stmt = conn.prepareStatement("INSERT INTO usuario(login,senha_hash) VALUES(?,?)",
          Statement.RETURN_GENERATED_KEYS);
      stmt.setString(1, p.login());
      stmt.setString(2, encoder.encode(p.senha()));
      return stmt;
    }, key);
    long id = key.getKey().longValue();
    jdbc.update("INSERT INTO professor(id_usuario,id_instituicao,nome,cpf,departamento) VALUES(?,?,?,?,?)", id,
        p.instituicaoId(), p.nome(), p.cpf(), p.departamento());
    String periodo = ConfiguracaoSistemaService.periodo(java.time.LocalDate.now());
    int moedas = configuracao.moedasPara(periodo);
    jdbc.update("INSERT INTO conta_moedas(id_usuario,saldo) VALUES(?,?)", id, moedas);
    jdbc.update("INSERT INTO recarga_semestre(id_professor,periodo,quantidade) VALUES(?,?,?)", id, periodo, moedas);
    jdbc.update("INSERT INTO movimentacao_moedas(id_destino,tipo,quantidade,motivo) VALUES(?,'RECARGA',?,?)", id, moedas,
        "Crédito inicial " + periodo);
  }

  @GetMapping
  public List<Map<String, Object>> listar() {
    return jdbc.queryForList(
        """
            SELECT p.id_usuario AS id, p.nome, p.cpf, p.departamento,
                   i.nome AS instituicao, u.login, COALESCE(c.saldo, 0) AS saldo,
                   (SELECT COUNT(DISTINCT m.id_destino) FROM movimentacao_moedas m WHERE m.id_origem=p.id_usuario AND m.tipo='TRANSFERENCIA') AS alunos_contemplados
            FROM professor p
            JOIN usuario u ON u.id = p.id_usuario
            JOIN instituicao_ensino i ON i.id = p.id_instituicao
            LEFT JOIN conta_moedas c ON c.id_usuario = p.id_usuario
            ORDER BY p.nome
            """);
  }

  @GetMapping("/{id}/alunos")
  public List<Map<String, Object>> alunos(@PathVariable Long id) {
    Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM professor WHERE id_usuario = ?", Integer.class, id);
    if (count == null || count == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,
          "Professor não encontrado");
    return jdbc.queryForList("""
        SELECT a.id_usuario AS id, a.nome, a.curso, pa.turma,
               i.nome AS instituicao, COALESCE(c.saldo,0) AS saldo,
               COALESCE(o.observacao,'') AS observacao
        FROM professor_aluno pa
        JOIN aluno a ON a.id_usuario=pa.id_aluno
        JOIN instituicao_ensino i ON i.id=a.id_instituicao
        LEFT JOIN conta_moedas c ON c.id_usuario=a.id_usuario
        LEFT JOIN professor_aluno_observacao o ON o.id_professor=pa.id_professor AND o.id_aluno=a.id_usuario
        WHERE pa.id_professor=? ORDER BY a.nome
        """, id);
  }

  public record VinculoRequest(Long alunoId, String turma) {
  }

  @GetMapping("/{id}/disponiveis")
  public List<Map<String, Object>> disponiveis(@PathVariable Long id) {
    validarProfessor(id);
    return jdbc.queryForList("""
        SELECT a.id_usuario AS id, a.nome, a.curso, i.nome AS instituicao
        FROM aluno a JOIN instituicao_ensino i ON i.id=a.id_instituicao
        WHERE NOT EXISTS (SELECT 1 FROM professor_aluno pa WHERE pa.id_professor=? AND pa.id_aluno=a.id_usuario)
        ORDER BY a.nome
        """, id);
  }

  private void validarProfessor(Long id) {
    Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM professor WHERE id_usuario=?", Integer.class, id);
    if (n == null || n == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,
          "Professor não encontrado");
  }

  @PostMapping("/{id}/alunos")
  @Transactional
  public void vincular(@PathVariable Long id, @RequestBody VinculoRequest request) {
    validarProfessor(id);
    if (request.alunoId() == null)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Selecione um aluno");
    Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM aluno WHERE id_usuario=?", Integer.class, request.alunoId());
    if (n == null || n == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Aluno não encontrado");
    String turma = request.turma() == null ? null : request.turma().trim();
    if (turma != null && turma.length() > 100)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Turma deve ter até 100 caracteres");
    jdbc.update("INSERT INTO professor_aluno(id_professor,id_aluno,turma) VALUES(?,?,?)", id, request.alunoId(), turma);
  }

  @PutMapping("/{id}/alunos/{alunoId}/turma")
  public void atualizarTurma(@PathVariable Long id, @PathVariable Long alunoId, @RequestBody VinculoRequest request) {
    String turma = request.turma() == null ? null : request.turma().trim();
    if (turma != null && turma.length() > 100)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Turma deve ter até 100 caracteres");
    if (jdbc.update("UPDATE professor_aluno SET turma=? WHERE id_professor=? AND id_aluno=?", turma, id, alunoId) == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,
          "Vínculo não encontrado");
  }

  @DeleteMapping("/{id}/alunos/{alunoId}")
  @Transactional
  public void desvincular(@PathVariable Long id, @PathVariable Long alunoId) {
    jdbc.update("DELETE FROM professor_aluno_observacao WHERE id_professor=? AND id_aluno=?", id, alunoId);
    if (jdbc.update("DELETE FROM professor_aluno WHERE id_professor=? AND id_aluno=?", id, alunoId) == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,
          "Vínculo não encontrado");
  }

  @GetMapping("/{id}/transferencias")
  public List<Map<String, Object>> transferencias(@PathVariable Long id) {
    return jdbc.queryForList("""
        SELECT a.nome AS aluno, m.quantidade, m.motivo, m.criado_em
        FROM movimentacao_moedas m JOIN aluno a ON a.id_usuario=m.id_destino
        WHERE m.id_origem=? AND m.tipo='TRANSFERENCIA' ORDER BY m.id DESC
        """, id);
  }

  public record ObservacaoRequest(String observacao) {
  }

  @PutMapping("/{id}/alunos/{alunoId}/observacao")
  public void salvarObservacao(@PathVariable Long id, @PathVariable Long alunoId,
      @RequestBody ObservacaoRequest request) {
    Integer count = jdbc.queryForObject("""
        SELECT COUNT(*) FROM professor_aluno WHERE id_professor = ? AND id_aluno = ?
        """, Integer.class, id, alunoId);
    if (count == null || count == 0)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Aluno não está vinculado ao professor");
    String note = request.observacao() == null ? "" : request.observacao().trim();
    if (note.length() > 1000)
      throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
          "Máximo de 1000 caracteres");
    jdbc.update("""
        INSERT INTO professor_aluno_observacao (id_professor, id_aluno, observacao)
        VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE observacao = VALUES(observacao)
        """, id, alunoId, note);
  }
}
