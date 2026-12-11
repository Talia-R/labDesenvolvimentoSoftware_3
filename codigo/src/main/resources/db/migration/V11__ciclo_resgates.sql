ALTER TABLE resgate
    MODIFY codigo VARCHAR(64) NULL,
    ADD estado VARCHAR(24) NOT NULL DEFAULT 'SOLICITADO',
    ADD validade_dias INT NULL,
    ADD estoque_reservado BOOLEAN NOT NULL DEFAULT FALSE,
    ADD enviado_em DATETIME(6) NULL,
    ADD vence_em DATETIME(6) NULL,
    ADD encerrado_em DATETIME(6) NULL,
    ADD INDEX ix_resgate_vencimento (estado, vence_em);

UPDATE resgate
SET estado = IF(utilizado_em IS NULL, 'AGUARDANDO_UTILIZACAO', 'CONFIRMADO'),
    encerrado_em = utilizado_em;

ALTER TABLE movimentacao_moedas
    ADD id_resgate_estornado BIGINT NULL UNIQUE,
    ADD FOREIGN KEY (id_resgate_estornado) REFERENCES resgate(id);

CREATE TABLE envio_resgate (
    id_resgate BIGINT NOT NULL,
    destinatario VARCHAR(7) NOT NULL,
    tentativas INT NOT NULL DEFAULT 0,
    proxima_tentativa DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    concluido BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id_resgate, destinatario),
    INDEX ix_envio_pendente (concluido, proxima_tentativa),
    FOREIGN KEY (id_resgate) REFERENCES resgate(id)
);
