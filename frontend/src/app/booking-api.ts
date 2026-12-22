import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';

export interface Slot { startsAt:string; endsAt:string }
export interface BookingPageData { name:string; trade:string|null; city:string|null; slotMinutes:number; slots:Slot[] }
export interface BookingRequest { startsAt:string; name:string; email:string; phone:string; address:string; postcode:string; city:string; accessNotes:string; description:string }
export interface Tracking { artisan:string; artisanPhone:string|null; startsAt:string; status:string; address:string }
export interface Booking { id:string; startsAt:string; endsAt:string; status:string; name:string; postcode:string; city:string; description:string; expiresAt:string; address:string|null; accessNotes:string|null; phone:string|null; email:string|null }
export interface Rule { weekday:number; start:string; end:string }
export interface Settings { enabled:boolean; trade:string; slotMinutes:number; minNoticeHours:number; rules:Rule[]; closedDays:string[] }
export interface Availability extends Settings { slug:string|null }

export const STATUS_LABELS:Record<string,string>={PENDING:'En attente',ACCEPTED:'Confirmé',REFUSED:'Refusé',CANCELLED:'Annulé',EXPIRED:'Expiré'};
export const formatWhen=(value:string)=>new Date(value).toLocaleString('fr-FR',{weekday:'long',day:'numeric',month:'long',hour:'2-digit',minute:'2-digit',timeZone:'Europe/Paris'});

@Injectable({providedIn:'root'})
export class BookingApi {
  private http=inject(HttpClient);
  page(slug:string){return this.http.get<BookingPageData>('/api/public/booking/'+encodeURIComponent(slug));}
  book(slug:string,body:BookingRequest){return this.http.post<{token:string}>('/api/public/booking/'+encodeURIComponent(slug),body);}
  tracking(token:string){return this.http.get<Tracking>('/api/public/bookings/'+encodeURIComponent(token));}
  cancel(token:string){return this.http.post<Tracking>('/api/public/bookings/'+encodeURIComponent(token)+'/cancel',{});}
  bookings(){return this.http.get<Booking[]>('/api/bookings');}
  answer(id:string,action:'accept'|'refuse'){return this.http.post<Booking>(`/api/bookings/${id}/${action}`,{});}
  availability(){return this.http.get<Availability>('/api/availability');}
  saveAvailability(body:Settings){return this.http.put<Availability>('/api/availability',body);}
}
