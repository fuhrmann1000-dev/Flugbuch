import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config/api-config';
import { HelperAdminDto, HelperPublicDto, HelperRegistrationRequest } from '../models/helper.model';

/**
 * Talks to /api/v1/helpers (tickets #54, #66). register/confirm/getPublicList
 * work without a login; getAdminList and delete need ORGANIZER or ADMIN.
 */
@Injectable({
    providedIn: 'root',
})
export class HelperService {
    private readonly httpClient = inject(HttpClient);
    private readonly apiBaseUrl = `${API_BASE_URL}/helpers`;

    /** Nothing is saved yet - a confirmation email goes out, see confirm(). */
    public register(request: HelperRegistrationRequest): Observable<void> {
        return this.httpClient.post<void>(`${this.apiBaseUrl}/register`, request);
    }

    /** Redeems the link from the confirmation email: creates or updates the helper. */
    public confirm(token: string): Observable<void> {
        const params = new HttpParams().set('token', token);
        return this.httpClient.get<void>(`${this.apiBaseUrl}/confirm`, { params });
    }

    /** Reduced view: first name, skills, days per event - no login required. */
    public getPublicList(): Observable<HelperPublicDto[]> {
        return this.httpClient.get<HelperPublicDto[]>(`${this.apiBaseUrl}/public`);
    }

    /** Full records including contact details, optionally for one event. */
    public getAdminList(eventId?: number | null): Observable<HelperAdminDto[]> {
        let params = new HttpParams();
        if (eventId != null) {
            params = params.set('eventId', eventId);
        }
        return this.httpClient.get<HelperAdminDto[]>(this.apiBaseUrl, { params });
    }

    public delete(id: number): Observable<void> {
        return this.httpClient.delete<void>(`${this.apiBaseUrl}/${id}`);
    }
}
