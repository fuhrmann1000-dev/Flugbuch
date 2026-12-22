import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config/api-config';
import {
    ConnectionTestResult, FtpSettings, FtpSettingsRequest, MailSettings, MailSettingsRequest,
} from '../models/settings.model';

/** Talks to /api/v1/admin/settings (ticket #74) - ADMIN only. */
@Injectable({
    providedIn: 'root',
})
export class AdminSettingsService {
    private readonly httpClient = inject(HttpClient);
    private readonly apiBaseUrl = `${API_BASE_URL}/admin/settings`;

    public getFtp(): Observable<FtpSettings> {
        return this.httpClient.get<FtpSettings>(`${this.apiBaseUrl}/ftp`);
    }

    public saveFtp(request: FtpSettingsRequest): Observable<FtpSettings> {
        return this.httpClient.put<FtpSettings>(`${this.apiBaseUrl}/ftp`, request);
    }

    public resetFtp(): Observable<FtpSettings> {
        return this.httpClient.delete<FtpSettings>(`${this.apiBaseUrl}/ftp`);
    }

    public testFtp(): Observable<ConnectionTestResult> {
        return this.httpClient.post<ConnectionTestResult>(`${this.apiBaseUrl}/ftp/test`, {});
    }

    public getMail(): Observable<MailSettings> {
        return this.httpClient.get<MailSettings>(`${this.apiBaseUrl}/mail`);
    }

    public saveMail(request: MailSettingsRequest): Observable<MailSettings> {
        return this.httpClient.put<MailSettings>(`${this.apiBaseUrl}/mail`, request);
    }

    public resetMail(): Observable<MailSettings> {
        return this.httpClient.delete<MailSettings>(`${this.apiBaseUrl}/mail`);
    }

    public testMail(to: string): Observable<ConnectionTestResult> {
        return this.httpClient.post<ConnectionTestResult>(`${this.apiBaseUrl}/mail/test`, { to });
    }
}
