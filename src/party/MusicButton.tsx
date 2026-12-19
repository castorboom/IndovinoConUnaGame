import { MutedIcon, VolumeIcon } from '../components/icons';
import type { MusicSwitch } from './music';

export function MusicButton({ music }: { music: MusicSwitch }) {
  return (
    <button type="button" className="icon-btn" aria-label={music.off ? 'Accendi la musica di sottofondo' : 'Spegni la musica di sottofondo'} onClick={music.toggle}>
      {music.off ? <MutedIcon /> : <VolumeIcon />}
    </button>
  );
}
