import { switchMap } from 'rxjs';
import { shrinkImages } from './shrink-image';
import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';

export interface Slot { startsAt:string; endsAt:string }
export interface Review { author:string; rating:number; comment:string|null; createdAt:string }
export interface BookingPageData { name:string; trades:string[]; city:string|null; slotMinutes:number; rating:number|null; reviewCount:number; reviews:Review[]; slots:Slot[] }
export interface Artisan { slug:string; name:string; trades:string[]; city:string|null; distanceKm:number; latitude:number; longitude:number; rating:number|null; reviewCount:number; slots:Slot[] }
export interface BookingRequest { startsAt:string; name:string; email:string; phone:string; address:string; postcode:string; city:string; accessNotes:string; description:string }
export interface Tracking { artisan:string; artisanPhone:string|null; artisanSlug:string; startsAt:string; status:string; address:string; photoCount:number; canReview:boolean; rating:number|null }
export interface Booking { id:string; startsAt:string; endsAt:string; status:string; name:string; postcode:string; city:string; description:string; expiresAt:string; address:string|null; accessNotes:string|null; phone:string|null; email:string|null; photoCount:number }
export interface Rule { weekday:number; start:string; end:string }
export interface Settings { enabled:boolean; trades:string[]; slotMinutes:number; minNoticeHours:number; rules:Rule[]; closedDays:string[]; listed:boolean; baseAddress:string|null; latitude:number|null; longitude:number|null; radiusKm:number }
export interface Availability extends Settings { slug:string|null; siretFilled:boolean; availableTrades:string[] }
export interface ClientAccount { email:string; name:string; phone:string|null; address:string|null; postcode:string|null; city:string|null }
export interface ClientBooking { id:string; artisan:string; startsAt:string; status:string; address:string }
export interface Preferences { email:boolean; push:boolean; sms:boolean; clientSms:boolean; smsPhone:string|null }
export interface Alerts { preferences:Preferences; emailConfigured:boolean; smsConfigured:boolean; pushPublicKey:string; feedUrl:string|null; calendars:{provider:'google'|'microsoft';configured:boolean;connected:boolean;error:string|null}[] }

export const STATUS_LABELS:Record<string,string>={PENDING:'En attente',PROPOSED:'Autre créneau proposé',ACCEPTED:'Confirmé',REFUSED:'Refusé',CANCELLED:'Annulé',EXPIRED:'Expiré'};
export const formatWhen=(value:string)=>new Date(value).toLocaleString('fr-FR',{weekday:'long',day:'numeric',month:'long',hour:'2-digit',minute:'2-digit',timeZone:'Europe/Paris'});
export const formatTime=(value:string)=>new Date(value).toLocaleTimeString('fr-FR',{hour:'2-digit',minute:'2-digit',timeZone:'Europe/Paris'});
/** Jour à Paris au format AAAA-MM-JJ. */
export const dayKey=(value:string|Date)=>new Intl.DateTimeFormat('en-CA',{timeZone:'Europe/Paris'}).format(new Date(value));

@Injectable({providedIn:'root'})
export class BookingApi {
  private http=inject(HttpClient);
  private ref(value:string){return '/api/public/bookings/'+encodeURIComponent(value);}
  trades(){return this.http.get<string[]>('/api/public/trades');}
  search(params:{trade:string;lat:number;lon:number;day:string;moment:string}){return this.http.get<Artisan[]>('/api/public/directory',{params});}
  page(slug:string){return this.http.get<BookingPageData>('/api/public/booking/'+encodeURIComponent(slug));}
  book(slug:string,body:BookingRequest){return this.http.post<{token:string}>('/api/public/booking/'+encodeURIComponent(slug),body);}
  tracking(ref:string){return this.http.get<Tracking>(this.ref(ref));}
  cancel(ref:string){return this.http.post<Tracking>(this.ref(ref)+'/cancel',{});}
  confirm(ref:string){return this.http.post<Tracking>(this.ref(ref)+'/confirm',{});}
  reschedule(ref:string,startsAt:string){return this.http.post<Tracking>(this.ref(ref)+'/reschedule',{startsAt});}
  addPhotos(ref:string,files:File[]){return shrinkImages(files).pipe(switchMap(photos=>{const data=new FormData();for(const photo of photos)data.append('photos',photo);return this.http.post<Tracking>(this.ref(ref)+'/photos',data);}));}
  review(ref:string,rating:number,comment:string){return this.http.post<Tracking>(this.ref(ref)+'/review',{rating,comment});}

  me(){return this.http.get<ClientAccount>('/api/client/me');}
  register(name:string,email:string,password:string){return this.http.post<ClientAccount>('/api/client/register',{name,email,password});}
  login(email:string,password:string){return this.http.post<ClientAccount>('/api/client/login',{email,password});}
  logout(){return this.http.post('/api/client/logout',{});}
  saveMe(body:Omit<ClientAccount,'email'>){return this.http.put<ClientAccount>('/api/client/me',body);}
  deleteMe(){return this.http.delete('/api/client/me');}
  myBookings(){return this.http.get<ClientBooking[]>('/api/client/bookings');}

  bookings(){return this.http.get<Booking[]>('/api/bookings');}
  ownSlots(){return this.http.get<Slot[]>('/api/bookings/slots');}
  answer(id:string,action:'accept'|'refuse'){return this.http.post<Booking>(`/api/bookings/${id}/${action}`,{});}
  propose(id:string,startsAt:string){return this.http.post<Booking>(`/api/bookings/${id}/propose`,{startsAt});}
  photo(id:string,index:number){return this.http.get(`/api/bookings/${id}/photos/${index}`,{responseType:'blob'});}
  availability(){return this.http.get<Availability>('/api/availability');}
  saveAvailability(body:Settings){return this.http.put<Availability>('/api/availability',body);}
  alerts(){return this.http.get<Alerts>('/api/alerts');}
  saveAlerts(body:Preferences){return this.http.put<Alerts>('/api/alerts',body);}
  testAlert(){return this.http.post('/api/alerts/test',{});}
  subscribePush(endpoint:string){return this.http.post('/api/alerts/push',{endpoint});}
  newFeed(){return this.http.post<Alerts>('/api/alerts/feed',{});}
  connectCalendar(provider:string){return this.http.post<{url:string}>(`/api/calendar/${provider}/connect`,{});}
  disconnectCalendar(provider:string){return this.http.delete<Alerts>('/api/calendar/'+provider);}
}
