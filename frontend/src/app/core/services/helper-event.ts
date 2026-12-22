import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config/api-config';
import { HelperDayCoverage, HelperEvent, HelperEventRequest } from '../models/helper.model';

/** Talks to /api/v1/helper-events (ticket #66). getOpen is public, the rest needs ORGANIZER or ADMIN. */
@Injectable({
    providedIn: 'root',
})
export class HelperEventService {
    private readonly httpClient = inject(HttpClient);
    private readonly apiBaseUrl = `${API_BASE_URL}/helper-events`;

    public getOpen(): Observable<HelperEvent[]> {
        return this.httpClient.get<HelperEvent[]>(`${this.apiBaseUrl}/open`);
    }

    public getAll(): Observable<HelperEvent[]> {
        return this.httpClient.get<HelperEvent[]>(this.apiBaseUrl);
    }

    public create(request: HelperEventRequest): Observable<HelperEvent> {
        return this.httpClient.post<HelperEvent>(this.apiBaseUrl, request);
    }

    public update(id: number, request: HelperEventRequest): Observable<HelperEvent> {
        return this.httpClient.put<HelperEvent>(`${this.apiBaseUrl}/${id}`, request);
    }

    public delete(id: number): Observable<void> {
        return this.httpClient.delete<void>(`${this.apiBaseUrl}/${id}`);
    }

    public coverage(id: number): Observable<HelperDayCoverage[]> {
        return this.httpClient.get<HelperDayCoverage[]>(`${this.apiBaseUrl}/${id}/coverage`);
    }

    public exportCsv(id: number): Observable<Blob> {
        return this.httpClient.get(`${this.apiBaseUrl}/${id}/export`, { responseType: 'blob' });
    }
}
