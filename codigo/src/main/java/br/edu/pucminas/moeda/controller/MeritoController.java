package br.edu.pucminas.moeda.controller;

import br.edu.pucminas.moeda.service.MeritoService;
import br.edu.pucminas.moeda.service.CicloResgateService;
import jakarta.servlet.http.HttpSession;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/merito")
public class MeritoController {
    private final MeritoService service;

    private final CicloResgateService ciclo;

    public MeritoController(MeritoService service, CicloResgateService ciclo) {
        this.ciclo = ciclo;
        this.service = service;
    }

    private long id(HttpSession s, String role) {
        if (!role.equals(s.getAttribute("role")))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Perfil não autorizado");
        return (Long) s.getAttribute("userId");
    }

    public record Transferencia(long alunoId, int quantidade, String motivo) {
    }

    public record Vantagem(String titulo, String descricao, String fotoUrl, int custo, Boolean ativa, Integer quantidadeDisponivel, String categoria) {
    }

    public record Cupom(String codigo) {
    }

    @GetMapping("/painel")
    public Map<String, Object> painel(HttpSession s) {
        String role = (String) s.getAttribute("role");
        return service.painel((Long) s.getAttribute("userId"), role);
    }

    @GetMapping("/vantagens")
    public List<Map<String, Object>> vantagens() {
        return service.vantagens();
    }

    @GetMapping("/minhas-vantagens")
    public List<Map<String, Object>> minhasVantagens(HttpSession s) {
        return service.minhasVantagens(id(s, "EMPRESA"));
    }

    @PostMapping("/vantagens")
    public void criar(@RequestBody Vantagem v, HttpSession s) {
        service.criarVantagem(id(s, "EMPRESA"), v.titulo(), v.descricao(), v.fotoUrl(), v.custo(), v.quantidadeDisponivel(), v.categoria());
    }

    @PutMapping("/vantagens/{id}")
    public void editar(@PathVariable long id, @RequestBody Vantagem v, HttpSession s) {
        service.alterarVantagem(id(s, "EMPRESA"), id, v.titulo(), v.descricao(), v.fotoUrl(), v.custo(),
                v.ativa() == null || v.ativa(), v.quantidadeDisponivel(), v.categoria());
    }

    @GetMapping("/alunos")
    public List<Map<String, Object>> alunos(HttpSession s) {
        return service.alunosDoProfessor(id(s, "PROFESSOR"));
    }

    @PostMapping("/transferencias")
    public void transferir(@RequestBody Transferencia t, HttpSession s) {
        service.transferir(id(s, "PROFESSOR"), t.alunoId(), t.quantidade(), t.motivo());
    }

    @PostMapping("/resgates/{vantagemId}")
    public Map<String, Object> resgatar(@PathVariable long vantagemId, HttpSession s) {
        return Map.of("id", service.resgatar(id(s, "ALUNO"), vantagemId), "estado", "SOLICITADO");
    }

    @GetMapping("/resgates")
    public List<Map<String, Object>> resgates(HttpSession s) {
        String role = (String) s.getAttribute("role");
        long user = (Long) s.getAttribute("userId");
        return role.equals("EMPRESA") ? service.resgatesEmpresa(user)
                : role.equals("ALUNO") ? service.resgatesAluno(user)
                : role.equals("ADMIN") ? ciclo.listarAdministracao() : List.of();
    }

    @PostMapping("/cupons/utilizar")
    public void utilizar(@RequestBody Cupom c, HttpSession s) {
        ciclo.confirmar(id(s, "EMPRESA"), c.codigo());
    }
    @PostMapping("/resgates/{id}/cancelar")
    public void cancelar(@PathVariable long id, HttpSession sessao) {
        String perfil = (String) sessao.getAttribute("role");
        long ator = "ADMIN".equals(perfil) ? 0L : id(sessao, "ALUNO");
        ciclo.cancelar(id, ator, "ADMIN".equals(perfil));
    }
}
