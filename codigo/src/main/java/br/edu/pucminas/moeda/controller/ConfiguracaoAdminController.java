package br.edu.pucminas.moeda.controller;

import br.edu.pucminas.moeda.service.ConfiguracaoSistemaService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/configuracoes")
public class ConfiguracaoAdminController {
    public record Atualizacao(@NotNull @Positive Long versao,
            @NotNull @Positive Integer moedasSemestre, @NotNull @Positive Integer validadeCupomDias) {}

    private final ConfiguracaoSistemaService configuracao;

    public ConfiguracaoAdminController(ConfiguracaoSistemaService configuracao) {
        this.configuracao = configuracao;
    }

    @GetMapping
    public ConfiguracaoSistemaService.Revisao consultar() {
        return configuracao.vigente();
    }

    @PutMapping
    public ConfiguracaoSistemaService.Revisao atualizar(@Valid @RequestBody Atualizacao dados, HttpSession sessao) {
        return configuracao.atualizar(dados.versao(), dados.moedasSemestre(), dados.validadeCupomDias(),
                (String) sessao.getAttribute("login"));
    }
}
