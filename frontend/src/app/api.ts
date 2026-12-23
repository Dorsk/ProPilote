import { shrinkImages } from './shrink-image';
import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Router } from '@angular/router';
import { catchError, switchMap, tap, throwError } from 'rxjs';
export interface Session { accessToken:string; userId:string; organizationId:string; role:'OWNER'|'TECH' }
export interface QuoteItem { description:string; quantity:number; unitPrice:number }
export interface Quote { id:string; number:number; title:string; sourceText:string|null; customerId:string|null; jobId:string|null; status:string; totalAmount:number; vatRate:number; vatAmount:number; totalIncl:number; items:QuoteItem[] }
export type QuoteSummary = Pick<Quote,'id'|'number'|'title'|'status'|'totalAmount'|'vatRate'|'vatAmount'|'totalIncl'> & { clientEmail:string|null };
export interface AdminOverview { organizationName:string; aiMonthlyQuota:number; aiUsed:number; members:{id:string;displayName:string;email:string;role:string;active:boolean}[]; modules:{feature:string;enabled:boolean;available:boolean}[] }
export interface AdminActivity { emailConfigured:boolean; smsConfigured:boolean; googleConfigured:boolean; microsoftConfigured:boolean; deliveries:{channel:string;waiting:number;failed:number;sent:number}[]; reviews:{rating:number;comment:string|null;author:string;at:string}[] }
export interface ActivityEntry {at:string;actorType:'PRO'|'CLIENT'|'SYSTEM';actor:string;feature:string;featureLabel:string;label:string;organization:string|null}
export interface ActivityLogPage {entries:ActivityEntry[];total:number;pageSize:number;features:{code:string;label:string}[];platform:boolean}
export interface Company {name:string;status:string|null;periodEnd:string|null;users:number;createdAt:string}
export interface Billing {configured:boolean;status:string|null;periodEnd:string|null;manageable:boolean}
export interface Dashboard {pendingBookings:number|null;visits:{startsAt:string;customer:string;place:string}[]|null;draftQuotes:number|null;sentQuotes:{count:number;total:number}|null;unpaid:{count:number;total:number}|null;followUpsDue:number|null;lowStock:number|null;setup:{code:string;done:boolean}[]}
export interface Customer {id:string;name:string;email:string|null;phone:string|null;address:string|null;postcode:string|null;city:string|null;followUpConsent:boolean}
export type CustomerInput={name:string;email:string;phone:string;address:string;postcode:string;city:string;followUpConsent:boolean};
export interface CompanyProfile {name:string;address:string|null;postcode:string|null;city:string|null;phone:string|null;contactEmail:string|null;siret:string|null;vatNumber:string|null;legalInfo:string|null;insuranceInfo:string|null;paymentTerms:string|null;quoteValidityDays:number;vatExempt:boolean;ownerEmail:string|null;billingEmail:string|null}
export interface Job {id:string;customerId:string;title:string;status:string;address:string|null}
export interface Appointment {id:string;customerId:string;jobId:string|null;startsAt:string;endsAt:string;postcode:string|null;city:string|null;status:string;address:string|null}
export interface InventoryItem {id:string;name:string;sku:string|null;location:'TRUCK'|'DEPOT';quantity:number;lowStockThreshold:number;lowStock:boolean}
export interface MaintenanceReminder {id:string;customerId:string;jobId:string|null;dueAt:string;recurrenceMonths:number;status:string}
export interface PaymentReminder {id:string;customerId:string;quoteId:string|null;amountDue:number;dueAt:string;level:number;status:string}
export interface FollowUp {id:string;quoteId:string;customerId:string;dueAt:string;stepDays:number;status:string}
export interface MissedCall {id:string;customerId:string|null;callerPhone:string;calledAt:string;transcription:string|null;summary:string|null}
export interface StoredFile {id:string;mimeType:string;sizeBytes:number}
export interface MaterialReceipt {id:string;jobId:string|null;fileId:string;totalAmount:number|null;createdAt:string}
export interface PreDiagnostic {id:string;customerId:string|null;jobId:string|null;expiresAt:string;description:string|null;photoCount:number;submittedAt:string|null}
export interface PreDiagnosticLink {id:string;path:string;expiresAt:string}
export interface DocumentSummary {id:string;jobId:string;fileId:string;summary:{mode:string;points:string[];warning:string};createdAt:string}
export interface HandoverReport {id:string;jobId:string;checklist:{label:string;done:boolean}[];photoCount:number;signed:boolean;signedAt:string|null}
const base='/api';
@Injectable({providedIn:'root'})
export class Api {
  private http=inject(HttpClient); private router=inject(Router);
  session=signal<Session|null>(null); flags=signal<Record<string,boolean>>({});
  login(email:string,password:string){return this.http.post<Session>(base+'/auth/login',{email,password},{withCredentials:true});}
  register(organizationName:string,displayName:string,email:string,password:string){return this.http.post<Session>(base+'/auth/register',{organizationName,displayName,email,password},{withCredentials:true});}
  refresh(){return this.http.post<Session>(base+'/auth/refresh',{}, {withCredentials:true});}
  features(){return this.http.get<{feature:string;enabled:boolean}[]>(base+'/features');}
  setSession(s:Session){this.session.set(s);this.http.get<{feature:string;enabled:boolean}[]>(base+'/features').subscribe({next:rows=>this.flags.set(Object.fromEntries(rows.map(r=>[r.feature,r.enabled])))});}
  logout(){this.http.post(base+'/auth/logout',{}, {withCredentials:true}).subscribe();this.session.set(null);this.flags.set({});this.router.navigateByUrl('/login');}
  quotes(){return this.http.get<QuoteSummary[]>(base+'/quotes');}
  quote(id:string){return this.http.get<Quote>(base+'/quotes/'+id);}
  quoteMailing(){return this.http.get<{configured:boolean;copies:string[]}>(base+'/quotes/email');}
  emailQuote(id:string,email:string){return this.http.post<Quote>(base+'/quotes/'+id+'/email',{email});}
  quotePdf(id:string){return this.http.get(base+'/quotes/'+id+'/pdf',{responseType:'blob'});}
  changeQuoteStatus(id:string,status:'SENT'|'ACCEPTED'|'REJECTED'){return this.http.patch<Quote>(base+'/quotes/'+id+'/status',{status});}
  createQuote(body:{title:string;sourceText:string;customerId:string|null;jobId:string|null;vatRate:number;items:QuoteItem[]}){return this.http.post<Quote>(base+'/quotes',body);}
  updateQuote(id:string,body:{title:string;sourceText:string;customerId:string|null;jobId:string|null;vatRate:number;items:QuoteItem[]}){return this.http.put<Quote>(base+'/quotes/'+id,body);}
  extractQuote(text:string){return this.http.post<{items:QuoteItem[]}>(base+'/quotes/extract',{text});}
  activityLog(filters:Record<string,string>,page:number){return this.http.get<ActivityLogPage>(base+'/admin/log',{params:{...filters,page}});}
  exportActivityLog(filters:Record<string,string>){return this.http.get(base+'/admin/log/export',{params:filters,responseType:'blob'});}
  companies(){return this.http.get<Company[]>(base+'/admin/companies');}
  billing(){return this.http.get<Billing>(base+'/billing');}
  billingRedirect(page:'checkout'|'portal'){return this.http.post<{url:string}>(base+'/billing/'+page,{});}
  adminActivity(){return this.http.get<AdminActivity>(base+'/admin/activity');}
  setMemberActive(id:string,active:boolean){return this.http.patch(base+'/admin/members/'+id,{active});}
  adminOverview(){return this.http.get<AdminOverview>(base+'/admin');}
  createTech(displayName:string,email:string,password:string){return this.http.post(base+'/admin/members',{displayName,email,password});}
  setFeature(feature:string,enabled:boolean){return this.http.put(base+'/admin/features/'+feature,{enabled}).pipe(tap(()=>this.flags.update(flags=>({...flags,[feature]:enabled}))));}
  customers(q=''){return this.http.get<Customer[]>(base+'/customers',{params:q?{q}:{}});}
  updateCustomer(id:string,body:CustomerInput){return this.http.put<Customer>(base+'/customers/'+id,body);}
  dashboard(){return this.http.get<Dashboard>(base+'/dashboard');}
  logo(){return this.http.get(base+'/admin/profile/logo',{responseType:'blob'});}
  uploadLogo(file:File){const body=new FormData();body.append('logo',file);return this.http.post(base+'/admin/profile/logo',body);}
  deleteLogo(){return this.http.delete(base+'/admin/profile/logo');}
  companyProfile(){return this.http.get<CompanyProfile>(base+'/admin/profile');}
  saveCompanyProfile(body:CompanyProfile){return this.http.put<CompanyProfile>(base+'/admin/profile',body);}
  createCustomer(body:CustomerInput){return this.http.post<Customer>(base+'/customers',body);}
  jobs(){return this.http.get<Job[]>(base+'/jobs');}
  createJob(body:{customerId:string;title:string;address:string}){return this.http.post<Job>(base+'/jobs',body);}
  updateJob(id:string,body:{title:string;address:string;status:string}){return this.http.put<Job>(base+'/jobs/'+id,body);}
  appointments(){return this.http.get<Appointment[]>(base+'/appointments');}
  createAppointment(body:{customerId:string;startsAt:string;endsAt:string;postcode:string;city:string}){return this.http.post<Appointment>(base+'/appointments',body);}
  inventory(location:'TRUCK'|'DEPOT'){return this.http.get<InventoryItem[]>(base+'/inventory/items',{params:{location}});}
  createInventoryItem(body:{name:string;sku:string;location:'TRUCK'|'DEPOT';quantity:number;lowStockThreshold:number}){return this.http.post<InventoryItem>(base+'/inventory/items',body);}
  moveInventory(id:string,delta:number){return this.http.post<InventoryItem>(base+'/inventory/items/'+id+'/movements',{delta});}
  maintenanceReminders(){return this.http.get<MaintenanceReminder[]>(base+'/maintenance-reminders');}
  createMaintenanceReminder(body:{customerId:string;dueAt:string;recurrenceMonths:number}){return this.http.post<MaintenanceReminder>(base+'/maintenance-reminders',body);}
  updateMaintenanceReminder(id:string,status:'SENT'|'CANCELLED'){return this.http.patch<MaintenanceReminder>(base+'/maintenance-reminders/'+id,{status});}
  paymentReminders(){return this.http.get<PaymentReminder[]>(base+'/payment-reminders');}
  createPaymentReminder(body:{customerId:string;amountDue:number;dueAt:string;level:number}){return this.http.post<PaymentReminder>(base+'/payment-reminders',body);}
  updatePaymentReminder(id:string,status:'SENT'|'PAID'|'CANCELLED'){return this.http.patch<PaymentReminder>(base+'/payment-reminders/'+id,{status});}
  followUps(){return this.http.get<FollowUp[]>(base+'/follow-ups');}
  missedCalls(){return this.http.get<MissedCall[]>(base+'/missed-calls');}
  createMissedCall(body:{customerId:string|null;callerPhone:string;calledAt:string;transcription:string;summary:string}){return this.http.post<MissedCall>(base+'/missed-calls',body);}
  uploadFile(file:File){return shrinkImages([file]).pipe(switchMap(([photo])=>{const data=new FormData();data.append('file',photo);return this.http.post<StoredFile>(base+'/files',data);}));}
  downloadFile(id:string){return this.http.get(base+'/files/'+id,{responseType:'blob'});}
  materialReceipts(){return this.http.get<MaterialReceipt[]>(base+'/material-receipts');}
  createMaterialReceipt(body:{fileId:string;jobId:string|null;totalAmount:number|null}){return this.http.post<MaterialReceipt>(base+'/material-receipts',body);}
  preDiagnostics(){return this.http.get<PreDiagnostic[]>(base+'/pre-diagnostics');}
  createPreDiagnostic(body:{customerId:string|null;jobId:string|null}){return this.http.post<PreDiagnosticLink>(base+'/pre-diagnostics',body);}
  preDiagnosticPhoto(id:string,index:number){return this.http.get(base+'/pre-diagnostics/'+id+'/photos/'+index,{responseType:'blob'});}
  publicPreDiagnosticStatus(token:string){return this.http.get<{available:boolean}>(base+'/public/pre-diagnostics/'+token);}
  submitPreDiagnostic(token:string,description:string,photos:File[]){return shrinkImages(photos).pipe(switchMap(small=>{const data=new FormData();data.append('description',description);for(const photo of small)data.append('photos',photo);return this.http.post(base+'/public/pre-diagnostics/'+token,data);}));}
  documentSummaries(){return this.http.get<DocumentSummary[]>(base+'/document-summaries');}
  createDocumentSummary(body:{jobId:string;fileId:string}){return this.http.post<DocumentSummary>(base+'/document-summaries',body);}
  handoverReports(){return this.http.get<HandoverReport[]>(base+'/handover-reports');}
  createHandoverReport(body:{jobId:string;checklist:{label:string;done:boolean}[];photoFileIds:string[]}){return this.http.post<HandoverReport>(base+'/handover-reports',body);}
  signHandoverReport(id:string,signatureFileId:string){return this.http.post<HandoverReport>(base+'/handover-reports/'+id+'/sign',{signatureFileId});}
  handoverPdf(id:string){return this.http.get(base+'/handover-reports/'+id+'/pdf',{responseType:'blob'});}
}
export const authInterceptor:HttpInterceptorFn=(req,next)=>{
  const api=inject(Api),token=api.session()?.accessToken;
  const sent=next(req.clone({setHeaders:token?{Authorization:`Bearer ${token}`}:{},withCredentials:true}));
  if(req.url.includes('/auth/refresh'))return sent;
  return sent.pipe(catchError((err:HttpErrorResponse)=>{
    if(err.status!==401 || req.url.includes('/auth/') || req.url.startsWith('/api/client/') || req.url.startsWith('/api/public/'))return throwError(()=>err);
    return api.refresh().pipe(switchMap(s=>{api.setSession(s);return next(req.clone({setHeaders:{Authorization:`Bearer ${s.accessToken}`},withCredentials:true}));}),catchError(e=>{api.session.set(null);return throwError(()=>e);}));
  }));
};
