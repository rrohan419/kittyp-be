package com.kittyp.notification.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kittyp.common.exception.CustomException;
import com.kittyp.clinic.entity.Clinic;
import com.kittyp.clinic.enums.PracticeModel;
import com.kittyp.clinic.repository.ClinicRepository;
import com.kittyp.doctor.repository.DoctorProfileRepository;
import com.kittyp.email.dto.ZeptoMailDto;
import com.kittyp.email.emailsender.IEmailSender;
import com.kittyp.email.model.ZeptoMailResponseModel;
import com.kittyp.notification.entity.PracticeMessage;
import com.kittyp.notification.enums.MessageChannel;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PracticeMessageDelivery {
    private final Msg91FlowSmsProvider smsProvider;
    private final WhatsAppService whatsAppService;
    private final IEmailSender<ZeptoMailDto, ZeptoMailResponseModel> zeptoMailSender;
    private final ObjectMapper objectMapper;
    private final MessagingTemplateCatalogService templateCatalog;
    private final KittypWhatsAppMessagingService kittypWhatsAppMessaging;
    private final DoctorProfileRepository doctorProfiles;
    private final ClinicRepository clinics;
    private final Environment environment;

    public String deliver(PracticeMessage message) {
        Map<String,Object> vars;
        try {
            vars=StringUtils.hasText(message.getTemplateVariables())
                    ? objectMapper.readValue(message.getTemplateVariables(),new TypeReference<Map<String,Object>>() {})
                    : Map.of();
        } catch(Exception e) { throw new CustomException("Message template variables are invalid",HttpStatus.BAD_REQUEST); }
        if(!StringUtils.hasText(message.getTemplateKey())
                && !(message.getChannel()==MessageChannel.EMAIL&&StringUtils.hasText(message.getEmailBody())))
            throw new CustomException("A configured approved template is required",HttpStatus.SERVICE_UNAVAILABLE);
        var template=message.getChannel()==MessageChannel.EMAIL&&StringUtils.hasText(message.getEmailBody())
                ? null : templateCatalog.require(message.getChannel(),message.getTemplateKey());
        if(template!=null&&template.variables()!=null) for(String key:template.variables()) {
            if(vars==null||!vars.containsKey(key))
                throw new CustomException("Message is missing a required approved-template variable",
                        HttpStatus.BAD_REQUEST);
        }
        return switch(message.getChannel()) {
            case SMS -> smsProvider.send(message,templateVariables(vars,template));
            case WHATSAPP -> sendWhatsApp(message,vars,template);
            case EMAIL -> sendEmail(message,vars,template);
        };
    }

    private String sendWhatsApp(PracticeMessage message,Map<String,Object> vars,
            com.kittyp.notification.model.MessagingDtos.ApprovedTemplate template) {
        if(!whatsAppService.isDeliveryEnabled())
            throw new CustomException("WhatsApp sending is disabled on the server. Set WHATSAPP_ENABLED=true to deliver messages.",
                    HttpStatus.SERVICE_UNAVAILABLE);
        if(template==null||template.requiresDocument())
            throw new CustomException("Document templates must be sent with an invoice PDF from Billing",
                    HttpStatus.BAD_REQUEST);
        WhatsAppSenderCredentials sender=kittypWhatsAppMessaging.requireSender();
        if(!whatsAppService.isConfigured(sender))
            throw new CustomException("WhatsApp delivery unavailable: Kittyp sender credentials are not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        String name=template==null?"":template.name();
        String language=template==null?"":template.language();
        if(!StringUtils.hasText(name)||!StringUtils.hasText(language))
            throw new CustomException("WhatsApp delivery unavailable: approved template is not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        String recipient=whatsAppService.toE164Digits(message.getRecipient());
        List<String> params=template.variables()==null?new ArrayList<>():
                template.variables().stream().map(key->vars.get(key)==null?"":String.valueOf(vars.get(key))).toList();
        String providerId=whatsAppService.sendTextTemplateWithId(
                sender,recipient,name,language,params);
        return providerId;
    }

    private String sendEmail(PracticeMessage message,Map<String,Object> vars,
            com.kittyp.notification.model.MessagingDtos.ApprovedTemplate approvedTemplate) {
        String template=approvedTemplate==null?"":approvedTemplate.name();
        boolean composedEmail=StringUtils.hasText(message.getEmailBody());
        if(!composedEmail&&!StringUtils.hasText(template))
            throw new CustomException("Email delivery unavailable: approved ZeptoMail template is not configured",
                    HttpStatus.SERVICE_UNAVAILABLE);
        ZeptoMailDto dto=new ZeptoMailDto();
        Map<String,Object> mergeInfo=new LinkedHashMap<>(vars);
        if(composedEmail) {
            String practiceTemplate=environment.getProperty("zoho.practice.message.template.id");
            if(!StringUtils.hasText(practiceTemplate))
                throw new CustomException("Email delivery unavailable: the Kittyp composed-message template is not configured",
                        HttpStatus.SERVICE_UNAVAILABLE);
            String clinicName=resolveClinicName(message);
            String petName=StringUtils.hasText(message.getPetName())?message.getPetName().trim():"your pet";
            String renderedSubject=renderSubjectTokens(message.getSubject(),petName,clinicName);
            mergeInfo.put("Customer_Name",StringUtils.hasText(message.getRecipientName())
                    ?message.getRecipientName().trim():"there");
            mergeInfo.put("clinic_name",clinicName);
            mergeInfo.put("pet_name",petName);
            mergeInfo.put("email_title",renderedSubject);
            mergeInfo.put("email_preheader",preheader(message.getEmailBody()));
            mergeInfo.put("message_html",textToHtml(message.getEmailBody()));
            dto.setTemplateKey(practiceTemplate);
            dto.setSubject(renderedSubject);
        } else {
            dto.setTemplateKey(template);
            dto.setSubject(message.getSubject());
        }
        dto.setRecipientEmail(message.getRecipient());
        dto.setRecipientName(message.getRecipientName());
        dto.setMergeInfo(mergeInfo);
        dto.setMessagingWalletFunded(true);
        if (message.getTenantType() == com.kittyp.notification.enums.MessageTenantType.CLINIC) {
            dto.setClinicAccountId(message.getTenantId());
        } else {
            doctorProfiles.findWithClinicById(message.getTenantId()).ifPresent(profile -> {
                Clinic clinic = profile.getClinic();
                if (clinic != null && clinic.getPracticeModel() == PracticeModel.PERSONAL_PRACTICE
                        && clinic.getOwner() != null
                        && clinic.getOwner().getId().equals(profile.getUser().getId())) {
                    dto.setClinicAccountId(clinic.getId());
                }
            });
        }
        ZeptoMailResponseModel response=zeptoMailSender.sendEmail(dto);
        return response==null ? null : response.getRequestId();
    }

    private String resolveClinicName(PracticeMessage message) {
        if (message.getTenantType() == com.kittyp.notification.enums.MessageTenantType.CLINIC) {
            return clinics.findById(message.getTenantId())
                    .map(Clinic::getName)
                    .filter(StringUtils::hasText)
                    .orElse("Kittyp Practice");
        }
        return doctorProfiles.findWithClinicById(message.getTenantId())
                .map(profile -> profile.getClinic() == null ? null : profile.getClinic().getName())
                .filter(StringUtils::hasText)
                .orElse("Kittyp Practice");
    }

    static String preheader(String text) {
        if (!StringUtils.hasText(text)) return "";
        String normalized=text.trim().replaceAll("\\s+"," ");
        return normalized.length()<=140?normalized:normalized.substring(0,137)+"...";
    }

    static String renderSubjectTokens(String subject,String petName,String clinicName) {
        if(subject==null) return "";
        return subject.replace("{{pet_name}}",petName)
                .replace("{{clinic_name}}",clinicName);
    }

    static String textToHtml(String text) {
        if (!StringUtils.hasText(text)) return "";
        String normalized=text.replace("\r\n","\n").replace('\r','\n').trim();
        return java.util.Arrays.stream(normalized.split("\\n\\s*\\n+"))
                .filter(StringUtils::hasText)
                .map(paragraph -> "<p style=\"margin:0 0 16px;\">"
                        + escapeHtml(paragraph.strip()).replace("\n","<br>")
                        + "</p>")
                .collect(java.util.stream.Collectors.joining());
    }

    private static String escapeHtml(String value) {
        return value.replace("&","&amp;")
                .replace("<","&lt;")
                .replace(">","&gt;")
                .replace("\"","&quot;")
                .replace("'","&#39;");
    }

    private Map<String,Object> templateVariables(Map<String,Object> vars,
            com.kittyp.notification.model.MessagingDtos.ApprovedTemplate template) {
        if(template==null||template.variables()==null)return vars==null?Map.of():vars;
        java.util.LinkedHashMap<String,Object> filtered=new java.util.LinkedHashMap<>();
        for(String key:template.variables()) if(vars.containsKey(key)) filtered.put(key,vars.get(key));
        return filtered;
    }
}
