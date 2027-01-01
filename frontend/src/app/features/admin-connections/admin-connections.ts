import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { HttpErrorResponse } from '@angular/common/http';
import { TranslatePipe, TranslateService } from '@ngx-translate/core';
import { AdminSettingsService } from '../../core/services/admin-settings';
import { AuthService } from '../../core/services/auth';
import {
    ConnectionTestResult, FtpSettings, FtpSettingsRequest, MailSettings, MailSettingsRequest, PrintJob, PrintSettings,
} from '../../core/models/settings.model';

type MailSecurity = 'NONE' | 'STARTTLS' | 'SSL';

/**
 * Admin page for the FTP access of the Schleppkladde import and the SMTP
 * server (ticket #74). Passwords are never loaded: the field stays empty and
 * only replaces the stored password when something is typed in.
 */
@Component({
    selector: 'app-admin-connections',
    standalone: true,
    imports: [CommonModule, FormsModule, TranslatePipe],
    templateUrl: './admin-connections.html',
    styleUrls: ['../helpers-list/helpers-list.scss', './admin-connections.scss'],
})
export class AdminConnectionsComponent implements OnInit {
    public readonly isAdmin = signal(false);

    public readonly ftp = signal<FtpSettings | null>(null);
    public ftpForm: FtpSettingsRequest = {
        enabled: false, host: null, port: 21, username: null, password: '', secure: true,
        remoteDirectory: '/', filePattern: '(?i).+\\.csv', failureMailTo: null,
    };
    public readonly ftpMessage = signal<ConnectionTestResult | null>(null);
    public readonly ftpBusy = signal(false);

    public readonly mail = signal<MailSettings | null>(null);
    public mailForm: MailSettingsRequest = {
        host: '', port: 587, username: null, password: '', auth: true, starttls: true, ssl: false, fromAddress: null,
    };
    public mailSecurity: MailSecurity = 'STARTTLS';
    public testRecipient = '';
    public readonly mailMessage = signal<ConnectionTestResult | null>(null);
    public readonly mailBusy = signal(false);

    public readonly print = signal<PrintSettings | null>(null);
    public printEnabled = false;
    public printMailTo: string | null = null;
    public readonly printJobs = signal<PrintJob[]>([]);
    public readonly newToken = signal<string | null>(null);
    public reprintDate = '';
    public rangeFrom = '';
    public rangeTo = '';
    public rangeCategory: 'ALL' | 'HG_GS' | 'UL' = 'ALL';
    public readonly printMessage = signal<ConnectionTestResult | null>(null);
    public readonly printBusy = signal(false);

    private readonly service = inject(AdminSettingsService);
    private readonly authService = inject(AuthService);
    private readonly translate = inject(TranslateService);

    public ngOnInit(): void {
        this.isAdmin.set(this.authService.isAdmin());
        if (!this.isAdmin()) {
            return;
        }
        this.service.getFtp().subscribe({ next: s => this.applyFtp(s), error: () => this.ftpFail('CONNECTIONS.LOAD_FAILED') });
        this.service.getMail().subscribe({ next: s => this.applyMail(s), error: () => this.mailFail('CONNECTIONS.LOAD_FAILED') });
        this.loadPrint();
    }

    // ---- Daily printout ----

    public loadPrint(): void {
        this.service.getPrint().subscribe({ next: s => this.applyPrint(s), error: () => this.printFail('CONNECTIONS.LOAD_FAILED') });
        this.service.getPrintJobs().subscribe({ next: jobs => this.printJobs.set(jobs), error: () => this.printJobs.set([]) });
    }

    public savePrint(): void {
        this.printBusy.set(true);
        this.service.savePrint(this.printEnabled, this.printMailTo || null).subscribe({
            next: s => {
                this.applyPrint(s);
                this.printBusy.set(false);
                this.printMessage.set({ ok: true, message: this.translate.instant('CONNECTIONS.SAVED') });
            },
            error: (e: HttpErrorResponse) => this.printFail(this.saveErrorKey(e))
        });
    }

    public createToken(): void {
        if (this.print()?.tokenSet && !window.confirm(this.translate.instant('CONNECTIONS.PRINT_TOKEN_REPLACE'))) {
            return;
        }
        this.service.newPrintToken().subscribe({
            next: r => {
                this.newToken.set(r.token);
                this.loadPrint();
            },
            error: () => this.printFail('CONNECTIONS.SAVE_FAILED')
        });
    }

    public copyToken(): void {
        const token = this.newToken();
        if (token) {
            void navigator.clipboard?.writeText(token);
        }
    }

    public reprint(): void {
        if (!this.reprintDate) {
            return;
        }
        this.printBusy.set(true);
        this.service.reprint(this.reprintDate).subscribe({
            next: jobs => {
                this.printBusy.set(false);
                this.printMessage.set({
                    ok: jobs.length > 0,
                    message: this.translate.instant(jobs.length > 0 ? 'CONNECTIONS.PRINT_QUEUED' : 'CONNECTIONS.PRINT_NO_FLIGHTS',
                        { count: jobs.length }),
                });
                this.loadPrint();
            },
            error: () => this.printFail('CONNECTIONS.SAVE_FAILED')
        });
    }

    /** Downloads one PDF of the period, every flying day on a new page (ticket #81). */
    public downloadRange(): void {
        if (!this.rangeValid()) {
            return;
        }
        this.printBusy.set(true);
        this.service.rangePdf(this.rangeFrom, this.rangeTo, this.rangeCategory).subscribe({
            next: blob => {
                this.printBusy.set(false);
                const url = URL.createObjectURL(blob);
                const link = document.createElement('a');
                link.href = url;
                link.download = `flugbuch-${this.rangeFrom}-bis-${this.rangeTo}-${({ ALL: 'alle', UL: 'ul', HG_GS: 'hg-gs' } as const)[this.rangeCategory]}.pdf`;
                link.click();
                URL.revokeObjectURL(url);
                this.printMessage.set(null);
            },
            error: (e: HttpErrorResponse) => this.printFail(e.status === 404 ? 'CONNECTIONS.PRINT_NO_FLIGHTS_RANGE' : 'CONNECTIONS.PRINT_FAILED')
        });
    }

    /** Sends every flying day of the period to the print computer (ticket #81). */
    public printRange(): void {
        if (!this.rangeValid() || !window.confirm(this.translate.instant('CONNECTIONS.PRINT_RANGE_CONFIRM'))) {
            return;
        }
        this.printBusy.set(true);
        this.service.printRange(this.rangeFrom, this.rangeTo).subscribe({
            next: jobs => {
                this.printBusy.set(false);
                this.printMessage.set({
                    ok: jobs.length > 0,
                    message: this.translate.instant(jobs.length > 0 ? 'CONNECTIONS.PRINT_QUEUED' : 'CONNECTIONS.PRINT_NO_FLIGHTS_RANGE',
                        { count: jobs.length }),
                });
                this.loadPrint();
            },
            error: () => this.printFail('CONNECTIONS.PRINT_FAILED')
        });
    }

    public rangeValid(): boolean {
        return !!this.rangeFrom && !!this.rangeTo && this.rangeFrom <= this.rangeTo;
    }

    // ---- FTP ----

    public saveFtp(): void {
        this.ftpBusy.set(true);
        this.ftpMessage.set(null);
        this.service.saveFtp({ ...this.ftpForm, password: this.ftpForm.password || null }).subscribe({
            next: s => {
                this.applyFtp(s);
                this.ftpBusy.set(false);
                this.ftpMessage.set({ ok: true, message: this.translate.instant('CONNECTIONS.SAVED') });
            },
            error: (e: HttpErrorResponse) => this.ftpFail(this.saveErrorKey(e))
        });
    }

    public testFtp(): void {
        this.ftpBusy.set(true);
        this.ftpMessage.set(null);
        this.service.testFtp().subscribe({
            next: r => {
                this.ftpBusy.set(false);
                this.ftpMessage.set(r);
            },
            error: () => this.ftpFail('CONNECTIONS.TEST_FAILED')
        });
    }

    public resetFtp(): void {
        if (!window.confirm(this.translate.instant('CONNECTIONS.RESET_CONFIRM'))) {
            return;
        }
        this.service.resetFtp().subscribe({ next: s => this.applyFtp(s), error: () => this.ftpFail('CONNECTIONS.SAVE_FAILED') });
    }

    // ---- Mail ----

    public onSecurityChange(): void {
        this.mailForm.starttls = this.mailSecurity === 'STARTTLS';
        this.mailForm.ssl = this.mailSecurity === 'SSL';
        this.mailForm.port = this.mailSecurity === 'SSL' ? 465 : this.mailSecurity === 'STARTTLS' ? 587 : 25;
    }

    public saveMail(): void {
        this.mailBusy.set(true);
        this.mailMessage.set(null);
        this.mailForm.starttls = this.mailSecurity === 'STARTTLS';
        this.mailForm.ssl = this.mailSecurity === 'SSL';
        this.service.saveMail({ ...this.mailForm, password: this.mailForm.password || null }).subscribe({
            next: s => {
                this.applyMail(s);
                this.mailBusy.set(false);
                this.mailMessage.set({ ok: true, message: this.translate.instant('CONNECTIONS.SAVED') });
            },
            error: (e: HttpErrorResponse) => this.mailFail(this.saveErrorKey(e))
        });
    }

    public testMail(): void {
        this.mailBusy.set(true);
        this.mailMessage.set(null);
        this.service.testMail(this.testRecipient).subscribe({
            next: r => {
                this.mailBusy.set(false);
                this.mailMessage.set(r);
            },
            error: () => this.mailFail('CONNECTIONS.TEST_RECIPIENT_REQUIRED')
        });
    }

    public resetMail(): void {
        if (!window.confirm(this.translate.instant('CONNECTIONS.RESET_CONFIRM'))) {
            return;
        }
        this.service.resetMail().subscribe({ next: s => this.applyMail(s), error: () => this.mailFail('CONNECTIONS.SAVE_FAILED') });
    }

    // ---- helpers ----

    private applyFtp(s: FtpSettings): void {
        this.ftp.set(s);
        this.ftpForm = {
            enabled: s.enabled, host: s.host, port: s.port || 21, username: s.username, password: '',
            secure: s.secure, remoteDirectory: s.remoteDirectory || '/', filePattern: s.filePattern || '(?i).+\\.csv',
            failureMailTo: s.failureMailTo,
        };
    }

    private applyMail(s: MailSettings): void {
        this.mail.set(s);
        this.mailForm = {
            host: s.host, port: s.port, username: s.username, password: '', auth: s.auth,
            starttls: s.starttls, ssl: s.ssl, fromAddress: s.fromAddress,
        };
        this.mailSecurity = s.ssl ? 'SSL' : s.starttls ? 'STARTTLS' : 'NONE';
    }

    private applyPrint(s: PrintSettings): void {
        this.print.set(s);
        this.printEnabled = s.enabled;
        this.printMailTo = s.failureMailTo;
    }

    private printFail(key: string): void {
        this.printBusy.set(false);
        this.printMessage.set({ ok: false, message: this.translate.instant(key) });
    }

    private saveErrorKey(e: HttpErrorResponse): string {
        if (e.status === 409) {
            return 'CONNECTIONS.NO_ENCRYPTION_KEY';
        }
        return e.status === 400 ? 'CONNECTIONS.INVALID' : 'CONNECTIONS.SAVE_FAILED';
    }

    private ftpFail(key: string): void {
        this.ftpBusy.set(false);
        this.ftpMessage.set({ ok: false, message: this.translate.instant(key) });
    }

    private mailFail(key: string): void {
        this.mailBusy.set(false);
        this.mailMessage.set({ ok: false, message: this.translate.instant(key) });
    }
}
