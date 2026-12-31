package dev.doungyie.mail;

import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("mysql & smtp")
public class MailClient implements DeliveryClient {
    public enum Result { SENT, RETRY, FAILED, UNKNOWN }
    private final Session session;
    private final String host, user, password;
    private final InternetAddress from;
    private final int port;

    public MailClient(@Value("${SMTP_HOST}") String host, @Value("${SMTP_PORT:587}") int port,
                      @Value("${SMTP_SECURITY:starttls}") String security, @Value("${SMTP_USERNAME}") String user,
                      @Value("${SMTP_PASSWORD}") String password, @Value("${DY_MAIL_FROM}") String from)
                      throws MessagingException {
        if (host.isBlank() || user.isBlank() || password.isBlank() ||
                !java.util.Set.of("ssl","starttls").contains(security))
            throw new IllegalArgumentException("Invalid SMTP configuration");
        this.host=host;
        this.port=port;
        this.user=user;
        this.password=password;
        this.from=new InternetAddress(from,true);
        this.from.validate();
        var options=new Properties();
        options.setProperty("mail.smtp.auth","true");
        options.setProperty("mail.smtp.ssl.checkserveridentity","true");
        options.setProperty("mail.smtp.ssl.enable",String.valueOf(security.equals("ssl")));
        options.setProperty("mail.smtp.starttls.enable",String.valueOf(security.equals("starttls")));
        options.setProperty("mail.smtp.starttls.required",String.valueOf(security.equals("starttls")));
        for (String field : new String[]{"connectiontimeout","timeout","writetimeout"})
            options.setProperty("mail.smtp."+field,"8000");
        session=Session.getInstance(options);
    }

    public Result send(String id, String to, String subject, String body) {
        Transport transport=null;
        boolean sending=false;
        try {
            var message=new MimeMessage(session);
            var recipient=new InternetAddress(to,true);
            recipient.validate();
            message.setFrom(from);
            message.setRecipient(Message.RecipientType.TO,recipient);
            message.setSubject(subject,"UTF-8");
            message.setText(body,"UTF-8");
            message.saveChanges();
            String address=from.getAddress();
            message.setHeader("Message-ID","<"+id+address.substring(address.lastIndexOf('@'))+">");
            transport=session.getTransport("smtp");
            transport.connect(host,port,user,password);
            sending=true;
            transport.sendMessage(message,new Address[]{recipient});
            return Result.SENT;
        } catch (SMTPSendFailedException failure) {
            return failure.getReturnCode()/100==4 ? Result.RETRY : Result.FAILED;
        } catch (AuthenticationFailedException | jakarta.mail.internet.AddressException invalid) {
            return Result.FAILED;
        } catch (MessagingException failure) {
            return sending ? Result.UNKNOWN : Result.RETRY;
        } finally {
            if (transport!=null) try { transport.close(); } catch (MessagingException ignored) { }
        }
    }
}
