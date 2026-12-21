// 12 nhân vật WIMM LIFE — giữ nguyên ID và bảng màu của catalog (data/characters.json).
// Mỗi loài chỉ khác ở tai, đuôi, mặt và chi tiết riêng; cơ thể dùng chung một bộ khung.

export const CHARACTERS = [
  { id: 'pet_wimmi', name: 'Wimmi', species: 'fox', primary: '#16845D', secondary: '#F4EBDD', accent: '#D9A84E', voice: 1.0 },
  { id: 'pet_mimi', name: 'Mimi', species: 'cat', primary: '#D98D83', secondary: '#FFF1E8', accent: '#CDAA75', voice: 1.15 },
  { id: 'pet_bunbun', name: 'Bunbun', species: 'rabbit', primary: '#D8B8A0', secondary: '#FFF7EC', accent: '#A8B98B', voice: 1.25 },
  { id: 'pet_bobi', name: 'Bobi', species: 'dog', primary: '#B98255', secondary: '#F5E5CF', accent: '#6D9B79', voice: 0.85 },
  { id: 'pet_pando', name: 'Pando', species: 'panda', primary: '#44504A', secondary: '#F5F3EA', accent: '#D9A84E', voice: 0.75 },
  { id: 'pet_kiko', name: 'Kiko', species: 'red_panda', primary: '#C76B42', secondary: '#F7E6D4', accent: '#4D8068', voice: 1.05 },
  { id: 'pet_lumi', name: 'Lumi', species: 'deer', primary: '#B78C62', secondary: '#F4E9D9', accent: '#A8BFA7', voice: 1.1 },
  { id: 'pet_toto', name: 'Toto', species: 'otter', primary: '#8A624C', secondary: '#F2E4D3', accent: '#6CA7A0', voice: 0.95 },
  { id: 'pet_pipi', name: 'Pipi', species: 'chick', primary: '#E8C64A', secondary: '#FFF4C9', accent: '#83A86B', voice: 1.45 },
  { id: 'pet_nori', name: 'Nori', species: 'hedgehog', primary: '#9B765D', secondary: '#F3E6D6', accent: '#8DAA8C', voice: 1.2 },
  { id: 'pet_sora', name: 'Sora', species: 'owl', primary: '#7D82A8', secondary: '#F2EAF0', accent: '#D9B66F', voice: 0.9 },
  { id: 'pet_aria', name: 'Aria', species: 'unicorn', primary: '#A88CCB', secondary: '#FFF2F8', accent: '#D9B66F', voice: 1.3 },
];

// 6 giai đoạn: scale theo catalog; headK = đầu to hơn ở Baby (chibi), cân đối dần.
export const STAGES = [
  { id: 'baby', scale: 0.78, headK: 1.18, bodyK: 0.86 },
  { id: 'young', scale: 0.88, headK: 1.1, bodyK: 0.93 },
  { id: 'explorer', scale: 0.96, headK: 1.04, bodyK: 1.0 },
  { id: 'adventurer', scale: 1.0, headK: 1.0, bodyK: 1.04 },
  { id: 'master', scale: 1.05, headK: 0.98, bodyK: 1.07 },
  { id: 'legend', scale: 1.1, headK: 0.97, bodyK: 1.1 },
];

export const EXPRESSIONS = ['neutral', 'happy', 'excited', 'proud', 'curious', 'surprised', 'thinking', 'encouraging', 'relaxed', 'sleepy', 'affectionate'];
export const CLIPS = ['idle', 'walk', 'run', 'jump', 'cheer', 'wave', 'play', 'rest', 'sleep', 'level_up', 'sad_soft', 'celebrate'];
export const ROOMS = ['room_ivory', 'room_garden', 'room_sunset', 'room_night', 'room_gold'];
export const WEARABLES = ['outfit_signature_scarf', 'hat_scholar', 'hat_explorer', 'glasses_round', 'scarf_winter', 'backpack_mini', 'crown_legend', 'bow_garden', 'wings_dream'];
export const FURNITURE = ['bed_mossy', 'sofa_forest', 'lamp_warm', 'pond_little', 'tree_apple'];

export function characterById(id) {
  return CHARACTERS.find(c => c.id === id) || CHARACTERS[0];
}
