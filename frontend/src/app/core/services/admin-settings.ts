import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../config/api-config';
import {
    ConnectionTestResult, FtpSettings, FtpSettingsRequest, MailSettings, MailSettingsRequest, PrintJob, PrintSettings,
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

    // ---- Daily printout (ticket #68) ----

    public getPrint(): Observable<PrintSettings> {
        return this.httpClient.get<PrintSettings>(`${API_BASE_URL}/admin/print/settings`);
    }

    public savePrint(enabled: boolean, failureMailTo: string | null): Observable<PrintSettings> {
        return this.httpClient.put<PrintSettings>(`${API_BASE_URL}/admin/print/settings`, { enabled, failureMailTo });
    }

    /** New token for the print computer; returned once, never again. */
    public newPrintToken(): Observable<{ token: string }> {
        return this.httpClient.post<{ token: string }>(`${API_BASE_URL}/admin/print/token`, {});
    }

    public getPrintJobs(): Observable<PrintJob[]> {
        return this.httpClient.get<PrintJob[]>(`${API_BASE_URL}/admin/print/jobs`);
    }

    public reprint(date: string): Observable<PrintJob[]> {
        return this.httpClient.post<PrintJob[]>(`${API_BASE_URL}/admin/print/jobs`, {}, { params: { date } });
    }

    /** One PDF over a period, every flying day on a new page (ticket #81). */
    public rangePdf(from: string, to: string, category: 'ALL' | 'HG_GS' | 'UL'): Observable<Blob> {
        return this.httpClient.get(`${API_BASE_URL}/admin/print/range`,
            { params: { from, to, category }, responseType: 'blob' });
    }

    /** Sends every flying day of a period to the print computer (ticket #81). */
    public printRange(from: string, to: string): Observable<PrintJob[]> {
        return this.httpClient.post<PrintJob[]>(`${API_BASE_URL}/admin/print/jobs/range`, {}, { params: { from, to } });
    }
}
