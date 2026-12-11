package br.edu.pucminas.moeda.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class NotificacaoService {
    private final JavaMailSender sender;
    @Value("${app.mail.enabled:false}")
    private boolean enabled;
    @Value("${app.mail.from:no-reply@moeda.local}")
    private String from;

    public NotificacaoService(JavaMailSender sender) {
        this.sender = sender;
    }

    public void enviarCupom(String destinatario, String assunto, String corpo) {
        if (!enabled) throw new IllegalStateException("Envio de e-mail desabilitado");
        SimpleMailMessage mensagem = new SimpleMailMessage();
        mensagem.setFrom(from);
        mensagem.setTo(destinatario);
        mensagem.setSubject(assunto);
        mensagem.setText(corpo);
        sender.send(mensagem);
    }

    public void aposCommit(String destinatario, String assunto, String corpo) {
        if (!enabled)
            return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    SimpleMailMessage msg = new SimpleMailMessage();
                    msg.setFrom(from);
                    msg.setTo(destinatario);
                    msg.setSubject(assunto);
                    msg.setText(corpo);
                    sender.send(msg);
                } catch (Exception e) {
                    org.slf4j.LoggerFactory.getLogger(NotificacaoService.class).error("Falha ao enviar email para {}",
                            destinatario, e);
                }
            }
        });
    }
}
