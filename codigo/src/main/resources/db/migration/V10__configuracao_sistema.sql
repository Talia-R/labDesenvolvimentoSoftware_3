CREATE TABLE configuracao_sistema (
    versao BIGINT NOT NULL PRIMARY KEY,
    moedas_semestre INT NOT NULL,
    validade_cupom_dias INT NOT NULL,
    periodo_credito VARCHAR(7) NULL,
    alterado_por VARCHAR(100) NOT NULL,
    alterado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE configuracao_vigente (
    id INT NOT NULL PRIMARY KEY,
    versao BIGINT NOT NULL,
    FOREIGN KEY (versao) REFERENCES configuracao_sistema(versao)
);

INSERT INTO configuracao_sistema (versao, moedas_semestre, validade_cupom_dias, alterado_por)
VALUES (1, 1000, 30, 'flyway');

INSERT INTO configuracao_vigente (id, versao) VALUES (1, 1);
