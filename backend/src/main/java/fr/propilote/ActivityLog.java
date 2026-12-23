package fr.propilote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Trace chaque action réussie : toutes les écritures, plus les téléchargements.
 * Une route absente du catalogue est tracée quand même, sous « Autre ».
 */
@Component
public class ActivityLog implements HandlerInterceptor {
    private static final String ORG="activity.org",USER="activity.user",CLIENT="activity.client",BOOKING="activity.booking";
    public record Kind(String feature,String label) {}
    static final Map<String,String> FEATURES=new LinkedHashMap<>();
    private static final Map<String,Kind> ACTIONS=new LinkedHashMap<>();
    static{
        String[] features={"ACCOUNT","Comptes et connexions","BOOKING","Réservation en ligne","APPOINTMENTS","Planning","ALERTS","Alertes et agendas","CUSTOMERS","Clients","JOBS","Chantiers","QUOTES","Devis",
                "INVENTORY","Stock","PRE_DIAGNOSTICS","Pré-diagnostic","MATERIAL_RECEIPTS","Tickets matériaux","DOCUMENT_SUMMARIES","Synthèse CCTP","HANDOVER_REPORTS","PV de réception",
                "MAINTENANCE_REMINDERS","Entretiens annuels","PAYMENT_REMINDERS","Litiges et impayés","MISSED_CALLS","Appels manqués","FILES","Fichiers","TEAM","Équipe","ADMIN","Administration","BILLING","Abonnement","OTHER","Autre"};
        for(int i=0;i<features.length;i+=2)FEATURES.put(features[i],features[i+1]);

        add("ACCOUNT","POST /api/auth/register","Création d'un compte artisan","POST /api/auth/login","Connexion","POST /api/auth/logout","Déconnexion",
                "POST /api/client/register","Création d'un compte particulier","POST /api/client/login","Connexion","POST /api/client/logout","Déconnexion",
                "PUT /api/client/me","Coordonnées modifiées","DELETE /api/client/me","Compte particulier supprimé");
        add("BOOKING","POST /api/public/booking/{slug}","Demande de rendez-vous","POST /api/public/bookings/{ref}/cancel","Rendez-vous annulé","POST /api/public/bookings/{ref}/reschedule","Déplacement demandé",
                "POST /api/public/bookings/{ref}/confirm","Créneau proposé accepté","POST /api/public/bookings/{ref}/photos","Photos ajoutées","POST /api/public/bookings/{ref}/review","Avis déposé",
                "POST /api/bookings/{id}/accept","Demande acceptée","POST /api/bookings/{id}/refuse","Demande refusée","POST /api/bookings/{id}/propose","Autre créneau proposé",
                "PUT /api/availability","Disponibilités modifiées","GET /api/bookings/{id}/photos/{index}","Photo consultée",
                "SYSTEM reminder","Rappel de rendez-vous préparé","SYSTEM expired","Demande expirée sans réponse");
        add("APPOINTMENTS","POST /api/appointments","Rendez-vous créé","PATCH /api/appointments/{id}","Rendez-vous modifié");
        add("ALERTS","PUT /api/alerts","Réglages d'alertes modifiés","POST /api/alerts/test","Alerte d'essai","POST /api/alerts/push","Notifications activées sur un appareil","POST /api/alerts/feed","Lien d'agenda généré",
                "POST /api/calendar/{provider}/connect","Connexion d'un agenda demandée","DELETE /api/calendar/{provider}","Agenda déconnecté");
        add("CUSTOMERS","POST /api/customers","Client ajouté","PUT /api/customers/{id}","Client modifié");
        add("JOBS","POST /api/jobs","Chantier ajouté","PUT /api/jobs/{id}","Chantier modifié");
        add("QUOTES","POST /api/quotes","Devis créé","PUT /api/quotes/{id}","Devis modifié","PATCH /api/quotes/{id}/status","Statut de devis modifié","POST /api/quotes/extract","Devis préparé par l'IA",
                "GET /api/quotes/{id}/pdf","PDF de devis téléchargé","POST /api/quotes/{id}/email","Devis envoyé par e-mail");
        add("INVENTORY","POST /api/inventory/items","Article ajouté","POST /api/inventory/items/{id}/movements","Mouvement de stock");
        add("PRE_DIAGNOSTICS","POST /api/pre-diagnostics","Lien de pré-diagnostic créé","POST /api/public/pre-diagnostics/{token}","Pré-diagnostic envoyé","GET /api/pre-diagnostics/{id}/photos/{index}","Photo consultée");
        add("MATERIAL_RECEIPTS","POST /api/material-receipts","Ticket enregistré");
        add("DOCUMENT_SUMMARIES","POST /api/document-summaries","Document analysé");
        add("HANDOVER_REPORTS","POST /api/handover-reports","PV créé","POST /api/handover-reports/{id}/sign","PV signé","GET /api/handover-reports/{id}/pdf","PDF de PV téléchargé");
        add("MAINTENANCE_REMINDERS","POST /api/maintenance-reminders","Entretien ajouté","PATCH /api/maintenance-reminders/{id}","Entretien modifié");
        add("PAYMENT_REMINDERS","POST /api/payment-reminders","Impayé ajouté","PATCH /api/payment-reminders/{id}","Impayé modifié");
        add("MISSED_CALLS","POST /api/missed-calls","Appel manqué ajouté");
        add("FILES","POST /api/files","Fichier envoyé","GET /api/files/{id}","Fichier téléchargé");
        add("TEAM","POST /api/admin/members","Technicien ajouté","PATCH /api/admin/members/{id}","Accès d'un technicien modifié");
        add("ADMIN","PUT /api/admin/features/{feature}","Module activé ou désactivé","PUT /api/admin/profile","Informations de l'entreprise modifiées","POST /api/admin/profile/logo","Logo ajouté","DELETE /api/admin/profile/logo","Logo retiré","GET /api/admin/log/export","Journal exporté");
        add("BILLING","POST /api/billing/checkout","Paiement de l'abonnement ouvert","POST /api/billing/portal","Gestion de l'abonnement ouverte","SYSTEM subscription","Abonnement mis à jour");
        // Actions reprises de l'ancien journal.
        add("ACCOUNT","REGISTER","Création d'un compte artisan","LOGIN","Connexion");
        add("BOOKING","BOOKING_ACCEPTED","Demande acceptée","BOOKING_REFUSED","Demande refusée","BOOKING_PROPOSED","Autre créneau proposé");
        add("ADMIN","FEATURE_FLAG_CHANGED","Module activé ou désactivé","ORGANIZATION_PROFILE_UPDATED","Informations de l'entreprise modifiées");
        add("TEAM","TEAM_MEMBER_CREATED","Technicien ajouté","TEAM_MEMBER_DISABLED","Technicien désactivé","TEAM_MEMBER_ENABLED","Technicien réactivé");
        add("QUOTES","QUOTE_PDF_EXPORT","PDF de devis téléchargé","QUOTE_STATUS_CHANGED","Statut de devis modifié");
        add("FILES","FILE_DOWNLOAD","Fichier téléchargé");
        add("HANDOVER_REPORTS","HANDOVER_PDF_EXPORT","PDF de PV téléchargé");
    }
    private static void add(String feature,String... pairs){for(int i=0;i<pairs.length;i+=2)ACTIONS.put(pairs[i],new Kind(feature,pairs[i+1]));}
    static String label(String action){var kind=ACTIONS.get(action);return kind==null?action:kind.label();}

    private final JdbcTemplate db;
    ActivityLog(JdbcTemplate db){this.db=db;}

    /** Pour les routes sans jeton artisan : le contrôleur précise qui agit et pour quelle entreprise. */
    static void context(HttpServletRequest request,UUID org,UUID user,UUID client,UUID booking){
        if(org!=null)request.setAttribute(ORG,org);
        if(user!=null)request.setAttribute(USER,user);
        if(client!=null)request.setAttribute(CLIENT,client);
        if(booking!=null)request.setAttribute(BOOKING,booking);
    }

    void system(UUID org,String action,UUID booking){write(org,"SYSTEM",null,null,booking,action);}

    @Override public void afterCompletion(HttpServletRequest request,HttpServletResponse response,Object handler,Exception error){
        if(error!=null||response.getStatus()>=400)return;
        String pattern=(String)request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if(pattern==null||!pattern.startsWith("/api/")||pattern.equals("/api/auth/refresh")||pattern.equals("/api/public/stripe/webhook"))return;
        String method=request.getMethod(),action=method+" "+pattern;
        if((method.equals("GET")||method.equals("HEAD")||method.equals("OPTIONS"))&&!ACTIONS.containsKey(action))return;

        UUID org=(UUID)request.getAttribute(ORG),user=(UUID)request.getAttribute(USER),client=(UUID)request.getAttribute(CLIENT),booking=(UUID)request.getAttribute(BOOKING);
        boolean clientSide=pattern.startsWith("/api/public/")||pattern.startsWith("/api/client/");
        var auth=SecurityContextHolder.getContext().getAuthentication();
        if(!clientSide&&auth!=null&&auth.getPrincipal() instanceof SecurityConfig.Principal p){
            org=p.organizationId();user=p.userId();
            if(pattern.startsWith("/api/bookings/")){
                @SuppressWarnings("unchecked") var variables=(Map<String,String>)request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                booking=UUID.fromString(variables.get("id"));
            }
        }
        // Une déconnexion sans session ouverte n'est l'action de personne.
        if(pattern.endsWith("/logout")&&user==null&&client==null)return;
        write(org,clientSide?"CLIENT":"PRO",user,client,booking,action);
    }

    private void write(UUID org,String actor,UUID user,UUID client,UUID booking,String action){
        var kind=ACTIONS.get(action);
        try{
            db.update("INSERT INTO activity_log(organization_id,actor_type,user_id,client_id,booking_id,feature,action) VALUES (?,?,?,?,?,?,?)",
                    org,actor,user,client,booking,kind==null?"OTHER":kind.feature(),action);
        }catch(RuntimeException ex){
            // Le journal ne doit jamais faire échouer l'action déjà effectuée.
            LoggerFactory.getLogger(ActivityLog.class).error("Action non journalisée : {}",action,ex);
        }
    }

    @Configuration
    static class Registration implements WebMvcConfigurer {
        private final ActivityLog log;
        Registration(ActivityLog log){this.log=log;}
        @Override public void addInterceptors(InterceptorRegistry registry){registry.addInterceptor(log);}
    }
}
