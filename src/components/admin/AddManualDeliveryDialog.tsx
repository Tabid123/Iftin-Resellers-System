import React, { useState, useEffect } from 'react';
import { supabase } from '@/integrations/supabase/client';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { Badge } from '@/components/ui/badge';
import { Switch } from '@/components/ui/switch';
import { useLanguage } from '@/contexts/LanguageContext';
import { toast } from '@/hooks/use-toast';
import { Loader2, Plus, Package, Send, FileText } from 'lucide-react';
import { Calendar } from '@/components/ui/calendar';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover';
import { CalendarIcon } from 'lucide-react';
import { format } from 'date-fns';
import { cn } from '@/lib/utils';
import { packagesForSystemCode } from '@/lib/packagesForSystemCode';

// --- Helper Functions ---

/** Normalize mobile prefixes while preserving short ADSL account numbers. */
function normalizePhoneForUssd(phone: string): string {
  const digits = phone.replace(/\D/g, '');
  if (/^252\d{9}$/.test(digits)) return digits.slice(3);
  if (/^0\d{9}$/.test(digits)) return digits.slice(1);
  return digits;
}

/** Format phone for storage: ensure 252 prefix */
function formatPhoneForStorage(phone: string): string {
  let p = phone.replace(/\D/g, '');
  if (!p.startsWith('252')) p = '252' + p;
  return p;
}

// --- Types ---

interface Provider {
  id: string;
  provider_name: string;
}

interface DataPackage {
  id: string;
  provider_id: string;
  package_name: string;
  data_amount: string;
  selling_price: number;
  bundles: DeliveryRule[];
  category_id: string | null;
}

interface PackageCategory {
  id: string;
  category_name: string;
  provider_id: string | null;
}

interface DeliveryRule {
  id: string;
  delivery_count: number;
  delay_minutes: number;
  target_package: { package_name: string };
}

interface ManualCatalog {
  providers: Provider[];
  packages: DataPackage[];
  categories: PackageCategory[];
}

interface AddManualDeliveryDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  deviceId: string;
  deviceName: string;
  simSlot: 1 | 2;
  providerName: string;
  onSuccess: () => void;
}

export const AddManualDeliveryDialog: React.FC<AddManualDeliveryDialogProps> = ({
  open,
  onOpenChange,
  deviceId,
  deviceName,
  simSlot,
  providerName,
  onSuccess,
}) => {
  const { language } = useLanguage();
  const [loading, setLoading] = useState(false);
  const [providers, setProviders] = useState<Provider[]>([]);
  const [packages, setPackages] = useState<DataPackage[]>([]);
  const [categories, setCategories] = useState<PackageCategory[]>([]);
  const [loadingPackages, setLoadingPackages] = useState(false);

  // Mode: true = auto-deliver, false = record only
  const [autoDeliver, setAutoDeliver] = useState(true);

  // Form state
  const [selectedProviderId, setSelectedProviderId] = useState<string>('');
  const [selectedCategoryId, setSelectedCategoryId] = useState<string>('');
  const [selectedPackageId, setSelectedPackageId] = useState<string>('');
  const [receiverPhone, setReceiverPhone] = useState('');
  const [senderPhone, setSenderPhone] = useState('');
  const [deliveryDate, setDeliveryDate] = useState<Date>(new Date());
  const [notes, setNotes] = useState('');

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    setLoadingPackages(true);
    setPackages([]);
    setCategories([]);
    void supabase.rpc('manual_delivery_catalog', { p_provider: selectedProviderId || null }).then(({ data, error }) => {
      if (cancelled) return;
      setLoadingPackages(false);
      if (error) {
        toast({
          title: language === 'so' ? 'Xirmooyinka lama soo qaadi karo' : 'Unable to load packages',
          description: error.message,
          variant: 'destructive',
        });
        return;
      }
      const catalog = data as unknown as ManualCatalog;
      setProviders(catalog.providers);
      setCategories(catalog.categories);
      setPackages(catalog.packages);
      if (!selectedProviderId) {
        const matching = catalog.providers.find(provider =>
          provider.provider_name.trim().toLowerCase() === providerName.trim().toLowerCase());
        if (matching) setSelectedProviderId(matching.id);
      }
    });
    return () => { cancelled = true; };
  }, [open, selectedProviderId, providerName, language]);

  const filteredPackages = packagesForSystemCode(packages, selectedProviderId, selectedCategoryId);
  const selectedPackage = filteredPackages.find(pkg => pkg.id === selectedPackageId);
  const bundleRules = selectedPackage?.bundles ?? [];

  // Reset form when dialog closes
  useEffect(() => {
    if (!open) {
      setSelectedProviderId('');
      setSelectedCategoryId('');
      setSelectedPackageId('');
      setReceiverPhone('');
      setSenderPhone('');
      setDeliveryDate(new Date());
      setNotes('');
      setAutoDeliver(true);
    }
  }, [open]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();

    if (!selectedProviderId || !selectedPackageId || !receiverPhone || loadingPackages ||
      !filteredPackages.some(pkg => pkg.id === selectedPackageId)) {
      toast({
        title: language === 'so' ? 'Fadlan buuxi dhammaan meelaha' : 'Please fill all required fields',
        variant: 'destructive',
      });
      return;
    }

    if (!autoDeliver && deliveryDate > new Date()) {
      toast({
        title: language === 'so' ? 'Taariikhdu ma noqon kartid mustaqbalka' : 'Date cannot be in the future',
        variant: 'destructive',
      });
      return;
    }

    setLoading(true);

    try {
      if (!selectedPackage) throw new Error('Package not found');
      const receiverNumber = normalizePhoneForUssd(receiverPhone);
      const formattedReceiverPhone = receiverNumber.length === 9 ? `252${receiverNumber}` : receiverNumber;
      const { error } = await supabase.rpc('submit_manual_device_delivery', {
        p_provider: selectedProviderId,
        p_package: selectedPackage.id,
        p_device: deviceId,
        p_sim: simSlot - 1,
        p_receiver: receiverNumber,
        p_sender: senderPhone ? formatPhoneForStorage(senderPhone) : null,
        p_notes: notes || null,
        p_delivered_at: autoDeliver ? null : deliveryDate.toISOString(),
      });
      if (error) throw error;

      toast({
        title: language === 'so' ? 'Dalabka waa la keydiyay' : 'Delivery saved successfully',
        description: `${selectedPackage.package_name} - ${formattedReceiverPhone}${bundleRules.length > 0 ? ` (${bundleRules.reduce((sum, r) => sum + r.delivery_count, 0)} bundled)` : ''}`,
      });

      onSuccess();
      onOpenChange(false);
    } catch (error: any) {
      console.error('Error adding manual delivery:', error);
      toast({
        title: language === 'so' ? 'Khalad ayaa dhacay' : 'Error occurred',
        description: error.message,
        variant: 'destructive',
      });
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-[425px] max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Plus className="h-5 w-5" />
            {language === 'so' ? 'Ku Dar Dalab Manual' : 'Add Manual Delivery'}
          </DialogTitle>
          <DialogDescription>
            {`${deviceName} - SIM ${simSlot} (${providerName})`}
          </DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="space-y-4">
          {/* Mode Toggle */}
          <div className="flex items-center justify-between bg-muted/50 rounded-lg p-3">
            <div className="flex items-center gap-2">
              {autoDeliver ? (
                <Send className="h-4 w-4 text-primary" />
              ) : (
                <FileText className="h-4 w-4 text-muted-foreground" />
              )}
              <div>
                <p className="text-sm font-medium">
                  {autoDeliver
                    ? (language === 'so' ? 'Otomaatig u dir' : 'Auto-deliver')
                    : (language === 'so' ? 'Diiwaangeli kaliya' : 'Record Only')}
                </p>
                <p className="text-xs text-muted-foreground">
                  {autoDeliver
                    ? (language === 'so' ? 'USSD si otomaatig ah loo diraa' : 'USSD sent automatically via Android')
                    : (language === 'so' ? 'Horey loo diray, keydiye kaliya' : 'Already delivered, just recording')}
                </p>
              </div>
            </div>
            <Switch checked={autoDeliver} onCheckedChange={setAutoDeliver} />
          </div>

          {/* Provider Selection */}
          <div className="space-y-2">
            <Label>Provider</Label>
            <Select value={selectedProviderId} onValueChange={(providerId) => {
              setSelectedProviderId(providerId);
              setSelectedCategoryId('');
              setSelectedPackageId('');
                    }}>
              <SelectTrigger>
                <SelectValue placeholder={language === 'so' ? 'Dooro provider' : 'Select provider'} />
              </SelectTrigger>
              <SelectContent>
                {providers.map((provider) => (
                  <SelectItem key={provider.id} value={provider.id}>
                    {provider.provider_name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          {/* Category Selection: optional; when selected, only its packages appear. */}
          <div className="space-y-2">
            <Label>{language === 'so' ? 'Category' : 'Category'}</Label>
            <Select
              value={selectedCategoryId || '__all__'}
              onValueChange={(categoryId) => {
                setSelectedCategoryId(categoryId === '__all__' ? '' : categoryId);
                setSelectedPackageId('');
                        }}
              disabled={!selectedProviderId || loadingPackages}
            >
              <SelectTrigger>
                <SelectValue placeholder={language === 'so' ? 'Dooro category' : 'Select category'} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="__all__">
                  {language === 'so' ? 'Dhammaan Categories' : 'All Categories'}
                </SelectItem>
                {categories.map(category => (
                  <SelectItem key={category.id} value={category.id}>
                    {category.category_name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          {/* Package Selection */}
          <div className="space-y-2">
            <Label>Package</Label>
            <Select
              value={selectedPackageId}
              onValueChange={setSelectedPackageId}
              disabled={!selectedProviderId || loadingPackages}
            >
              <SelectTrigger>
                <SelectValue placeholder={
                  loadingPackages
                    ? (language === 'so' ? 'Waa la soo qaadayaa...' : 'Loading...')
                    : (language === 'so' ? 'Dooro package' : 'Select package')
                } />
              </SelectTrigger>
              <SelectContent>
                {filteredPackages.map((pkg) => (
                  <SelectItem key={pkg.id} value={pkg.id}>
                    {pkg.package_name} - {pkg.data_amount} (${pkg.selling_price})
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>

          {/* Bundle Info */}
          {bundleRules.length > 0 && (
            <div className="bg-blue-500/10 border border-blue-500/20 rounded-lg p-3 text-sm">
              <div className="flex items-center gap-2 font-medium mb-1">
                <Package className="h-4 w-4 text-blue-500" />
                {language === 'so' ? 'Xirmad isku xiran' : 'Bundled Package'}
              </div>
              <p className="text-xs text-muted-foreground">
                {language === 'so'
                  ? `${bundleRules.reduce((sum, r) => sum + r.delivery_count, 0)} delivery ayaa la sameyn doonaa`
                  : `${bundleRules.reduce((sum, r) => sum + r.delivery_count, 0)} deliveries will be created`}
              </p>
              <div className="mt-2 space-y-1">
                {bundleRules.map((rule) => (
                  <div key={rule.id} className="text-xs flex justify-between">
                    <span>{rule.target_package?.package_name || 'Unknown'} x{rule.delivery_count}</span>
                    {rule.delay_minutes > 0 && <Badge variant="outline" className="text-[10px]">{rule.delay_minutes}m delay</Badge>}
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Receiver Phone */}
          <div className="space-y-2">
            <Label>{language === 'so' ? 'Numberka Qaataha' : 'Receiver Phone'}</Label>
            <Input type="tel" inputMode="numeric" pattern="[0-9]*" placeholder={language === 'so' ? 'Lambarka telefoonka ama ADSL' : 'Phone or ADSL number'} value={receiverPhone} onChange={(e) => setReceiverPhone(e.target.value.replace(/\D/g, ''))} />
          </div>

          {/* Sender Phone (Optional) */}
          <div className="space-y-2">
            <Label>{language === 'so' ? 'Numberka Macmiilka (ikhtiyaari)' : 'Customer Phone (optional)'}</Label>
            <Input type="tel" inputMode="numeric" pattern="[0-9]*" placeholder="61XXXXXXX" value={senderPhone} onChange={(e) => setSenderPhone(e.target.value)} maxLength={9} />
          </div>

          {/* Delivery Date — Record Only mode only */}
          {!autoDeliver && (
            <div className="space-y-2">
              <Label>{language === 'so' ? 'Taariikhda Delivery' : 'Delivery Date'}</Label>
              <Popover>
                <PopoverTrigger asChild>
                  <Button variant="outline" className={cn('w-full justify-start text-left font-normal', !deliveryDate && 'text-muted-foreground')}>
                    <CalendarIcon className="mr-2 h-4 w-4" />
                    {deliveryDate ? format(deliveryDate, 'PPP') : (language === 'so' ? 'Dooro taariikh' : 'Pick a date')}
                  </Button>
                </PopoverTrigger>
                <PopoverContent className="w-auto p-0">
                  <Calendar
                    mode="single"
                    selected={deliveryDate}
                    onSelect={(date) => date && setDeliveryDate(date)}
                    disabled={(date) => date > new Date()}
                    initialFocus
                    className={cn("p-3 pointer-events-auto")}
                  />
                </PopoverContent>
              </Popover>
            </div>
          )}

          {/* Notes */}
          <div className="space-y-2">
            <Label>{language === 'so' ? 'Faahfaahin (ikhtiyaari)' : 'Notes (optional)'}</Label>
            <Textarea placeholder={language === 'so' ? 'Faahfaahin dheeraad ah...' : 'Additional notes...'} value={notes} onChange={(e) => setNotes(e.target.value)} rows={2} />
          </div>

          {/* Submit Button */}
          <div className="flex gap-2 pt-2">
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)} className="flex-1">
              {language === 'so' ? 'Ka noqo' : 'Cancel'}
            </Button>
            <Button type="submit" disabled={loading} className="flex-1">
              {loading ? (
                <><Loader2 className="mr-2 h-4 w-4 animate-spin" />{language === 'so' ? 'Waa la keydiyaa...' : 'Saving...'}</>
              ) : autoDeliver ? (
                <><Send className="mr-2 h-4 w-4" />{language === 'so' ? 'U Dir' : 'Send'}</>
              ) : (
                <><Plus className="mr-2 h-4 w-4" />{language === 'so' ? 'Ku Dar' : 'Add'}</>
              )}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
};
